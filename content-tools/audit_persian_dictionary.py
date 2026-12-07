#!/usr/bin/env python3
"""Evidence-backed review of Persian dictionary changes against French Wiktionary.

Stages: prepare builds an immutable, evidence-rich batch; review fills resumable model
checkpoints; apply stages only high-confidence, evidence-cited decisions into a copy;
publish promotes those decisions only when the canonical source still matches its snapshot.
"""
import argparse
import csv
import gzip
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import gen_persian_meanings as gen

SCHEMA = {"type":"object","additionalProperties":False,"required":["items"],"properties":{"items":{"type":"array","items":{"type":"object","additionalProperties":False,"required":["id","decision","confidence","final_fa","evidence_ids","reason"],"properties":{"id":{"type":"string"},"decision":{"type":"string","enum":["old","new","equivalent","uncertain"]},"confidence":{"type":"string","enum":["high","low"]},"final_fa":{"type":["string","null"]},"evidence_ids":{"type":"array","items":{"type":"string"}},"reason":{"type":"string"}}}}}}
PROMPT = """You are an independent French-Persian lexicography reviewer. Decide whether old_fa or new_fa better translates the supplied English sense, using French Wiktionary senses/examples as primary evidence and English only as a disambiguating gloss. Do not invent evidence. Choose equivalent only when both translations are equally accurate and complete. Choose uncertain when the French evidence does not establish this sense or both candidates have problems. For old/new, final_fa must be that candidate verbatim; for equivalent choose the clearer candidate verbatim. Return evidence_ids only from supplied evidence. High confidence requires direct French evidence matching this sense; otherwise use low and uncertain. reason should briefly explain the semantic match in Persian. Return every id exactly once.\n\n"""

def dump(path, value):
    path=Path(path); path.parent.mkdir(parents=True,exist_ok=True)
    tmp=path.with_suffix(path.suffix+".tmp")
    tmp.write_text(json.dumps(value,ensure_ascii=False,separators=(",",":"))+"\n",encoding="utf-8")
    os.replace(tmp,path)

def sha(path):
    h=hashlib.sha256()
    with open(path,"rb") as f:
        for b in iter(lambda:f.read(1024*1024),b""): h.update(b)
    return h.hexdigest()

def norm(s): return re.sub(r"\s+"," ",str(s or "").casefold()).strip()

def load_pack(source):
    index=json.loads((source/"index.json").read_text(encoding="utf-8")); rows=[]
    for key in index["shards"]:
        if not re.fullmatch(r"[a-z_]+",key): raise ValueError(f"unsafe shard key {key!r}")
        path=source/f"{key}.json"
        data=json.loads(path.read_text(encoding="utf-8"))
        for ei,e in enumerate(data["entries"]):
            for si,s in enumerate(e[7]):
                rows.append({"id":f"{key}.json:{ei}:{si}","shard":f"{key}.json","entry_index":ei,"sense_index":si,"word":e[1],"pos":e[2],"en":s[0],"fa":s[1]})
    return index,rows

def load_comparisons(tsv):
    with open(tsv,encoding="utf-8",newline="") as f: rows=list(csv.DictReader(f,delimiter="\t"))
    return [r for r in rows if r.get("preference")=="uncertain"]

def collect_fr_evidence(dump_path, words):
    wanted=set(words); result={w:[] for w in wanted}
    with gzip.open(dump_path,"rt",encoding="utf-8") as f:
        for line in f:
            try: x=json.loads(line)
            except json.JSONDecodeError: continue
            word=x.get("word")
            if word not in wanted or x.get("lang")!="Français": continue
            pos=x.get("pos")
            already=sum(e["pos"]==pos for e in result[word])
            for si,s in enumerate(x.get("senses",[])):
                glosses=s.get("glosses",[])
                examples=s.get("examples",[])
                if not glosses and not examples: continue
                result[word].append({"id":f"fr:{word}:{pos or '?'}:{si}","pos":pos,"glosses":[g[:350] for g in glosses[:2]],"examples":[e.get("text","")[:240] for e in examples[:1] if e.get("text")]})
                already+=1
    return result

def prepare(audit_tsv, source, fr_dump, out):
    audit_tsv=Path(audit_tsv).resolve(); source=Path(source).resolve(); fr_dump=Path(fr_dump).resolve(); out=Path(out).resolve()
    if out==source or source in out.parents: raise ValueError("OUT must be outside SOURCE")
    if out.exists(): raise ValueError("OUT already exists; choose a fresh run directory")
    audit=load_comparisons(audit_tsv); index,pack_rows=load_pack(source)
    bykey={}
    for r in pack_rows: bykey.setdefault((r["word"],r["pos"],norm(r["en"])),[]).append(r)
    comparisons=[]
    for i,c in enumerate(audit):
        keys=[(c["word"],c["pos"],norm(c["english"]))]
        candidates=[r for k in keys for r in bykey.get(k,[])]
        # Avoid silently applying a report row to an ambiguous duplicate sense.
        if len(candidates)!=1: continue
        d=candidates[0]
        if norm(d["fa"]) not in {norm(c["old_fa"]),norm(c["new_fa"])}: continue
        comparisons.append({"id":f"audit-{i+1:03}",**d,"old_fa":c["old_fa"],"new_fa":c["new_fa"],"stage":c["stage"]})
    if not comparisons: raise ValueError("no unambiguous comparison rows matched dictionary senses")
    evidence=collect_fr_evidence(fr_dump,{r["word"] for r in comparisons})
    for r in comparisons:
        r["french_evidence"]=[e for e in evidence.get(r["word"],[]) if e["pos"] in (r["pos"],None)]
    out.mkdir(parents=True)
    snapshot={p.name:sha(p) for p in source.glob("*.json")}
    shutil.copytree(source,out/"source-pack")
    manifest={"source":str(source),"source_hashes":snapshot,"french_dump":str(fr_dump),"french_dump_sha256":sha(fr_dump),"audit_tsv":str(audit_tsv),"comparisons":comparisons,"source_index_version":index.get("version"),"model":"gpt-6-luna","effort":"low","apply_policy":"only high-confidence old/new/equivalent decisions with cited supplied evidence; always stage to output copy"}
    dump(out/"manifest.json",manifest)
    return len(comparisons),sum(bool(r["french_evidence"]) for r in comparisons)

def validate(items, expected):
    if not isinstance(items,list): raise ValueError("model items must be list")
    got={}
    for x in items:
        if not isinstance(x,dict) or x.get("id") in got: raise ValueError("malformed or duplicate decision")
        if set(x)!={"id","decision","confidence","final_fa","evidence_ids","reason"}: raise ValueError("unexpected decision fields")
        if x["decision"] not in ("old","new","equivalent","uncertain") or x["confidence"] not in ("high","low") or not isinstance(x["evidence_ids"],list) or not isinstance(x["reason"],str): raise ValueError("invalid decision values")
        got[x["id"]]=x
    if set(got)!=set(expected): raise ValueError("missing or extra response IDs")
    return got

def review_payload(rows):
    # Share each French sense once per batch; retain all senses to avoid missing rare meanings.
    evidence={}
    items=[]
    for row in rows:
        refs=[]
        for entry in row["french_evidence"]:
            evidence[entry["id"]]={"id":entry["id"],"glosses":entry["glosses"]}
            refs.append(entry["id"])
        items.append({k:row[k] for k in ("id","word","pos","en","old_fa","new_fa")}|{"evidence_ids":refs})
    return PROMPT+json.dumps({"evidence":list(evidence.values()),"items":items},ensure_ascii=False,separators=(",",":"))


def review(out, batch_size=30, shard=(0,1)):
    out=Path(out).resolve(); m=json.loads((out/"manifest.json").read_text()); rows=m["comparisons"]
    if batch_size < 1: raise ValueError("batch size must be positive")
    if shard[1] < 1 or not 0 <= shard[0] < shard[1]: raise ValueError("shard must be i/n with 0 <= i < n")
    rows=[r for n,r in enumerate(rows) if n % shard[1] == shard[0]]
    work=out/(f"worker-{shard[0]}" if shard[1]>1 else "")
    work.mkdir(parents=True,exist_ok=True)
    checkpoint=work/"decisions.json"; got=json.loads(checkpoint.read_text()) if checkpoint.exists() else {}
    if set(got)-{r["id"] for r in rows}: raise ValueError("checkpoint has unknown ids")
    for row in rows:
        if not row["french_evidence"] and row["id"] not in got:
            got[row["id"]]={"id":row["id"],"decision":"uncertain","confidence":"low","final_fa":None,"evidence_ids":[],"reason":"شاهد فرانسوی موجود نیست؛ نیازمند بررسی جداگانه"}
    dump(checkpoint,got)
    for start in range(0,len(rows),batch_size):
        chunk=[r for r in rows[start:start+batch_size] if r["id"] not in got]
        if not chunk: continue
        prompt=review_payload(chunk)
        for attempt in range(3):
            try:
                result=gen.ask_codex(prompt,SCHEMA,str(work/"model-usage.jsonl"))
                checked=validate(result.get("items"),{r["id"] for r in chunk})
                break
            except Exception:
                if attempt==2: raise
                time.sleep(2**attempt)
        got.update(checked); dump(checkpoint,got)
    return len(got)

def apply(out):
    out=Path(out).resolve(); m=json.loads((out/"manifest.json").read_text()); cp=out/"decisions.json"
    if cp.exists():
        decisions=json.loads(cp.read_text())
    else:
        decisions={}
        workers=sorted(out.glob("worker-*/decisions.json"))
        if not workers: raise ValueError("no review checkpoints found")
        for worker in workers:
            part=json.loads(worker.read_text())
            if set(decisions)&set(part): raise ValueError("overlapping review checkpoints")
            decisions.update(part)
    decisions=validate(list(decisions.values()),{r["id"] for r in m["comparisons"]})
    source=Path(m["source"])
    if {p.name:sha(p) for p in source.glob("*.json")}!=m["source_hashes"]: raise ValueError("source pack changed after prepare")
    approved=[]; skipped=[]
    for r in m["comparisons"]:
        d=decisions[r["id"]]; valid_evidence={e["id"] for e in r["french_evidence"]}
        allowed=(d["confidence"]=="high" and d["decision"]!="uncertain" and d["evidence_ids"] and set(d["evidence_ids"])<=valid_evidence and d["final_fa"] in (r["old_fa"],r["new_fa"]) and gen.valid_fa(d["final_fa"]))
        if allowed: approved.append((r,d))
        else: skipped.append((r,d))
    pack=out/"source-pack"; grouped={}
    for r,d in approved: grouped.setdefault(r["shard"],[]).append((r,d))
    changed=0
    for shard,updates in grouped.items():
        p=pack/shard; data=json.loads(p.read_text(encoding="utf-8"))
        for r,d in updates:
            sense=data["entries"][r["entry_index"]][7][r["sense_index"]]
            if norm(sense[0])!=norm(r["en"]): raise ValueError(f"sense changed since prepare: {r['id']}")
            if norm(sense[1])==norm(d["final_fa"]): continue
            if norm(sense[1])!=norm(r["fa"]): raise ValueError(f"sense changed since prepare: {r['id']}")
            sense[1]=d["final_fa"]; changed+=1
        dump(p,data)
    if changed and json.loads((pack/"index.json").read_text(encoding="utf-8")).get("reverse"):
        builder=Path(m["source"]).parent.parent/"tools"/"build.py"
        if not builder.is_file(): raise ValueError(f"dictionary pack builder not found: {builder}")
        subprocess.run([sys.executable,str(builder),"--refresh-reverse-shards","--output",str(pack)],check=True)
    with (out/"review-report.tsv").open("w",encoding="utf-8",newline="") as f:
        w=csv.writer(f,delimiter="\t"); w.writerow(["id","word","pos","english","old_fa","new_fa","decision","final_fa","confidence","evidence_ids","reason","applied"])
        for r in m["comparisons"]:
            d=decisions[r["id"]]; is_applied=any(x[0]["id"]==r["id"] for x in approved)
            w.writerow([r["id"],r["word"],r["pos"],r["en"],r["old_fa"],r["new_fa"],d["decision"],d["final_fa"],d["confidence"],";".join(d["evidence_ids"]),d["reason"],is_applied])
    dump(out/"apply-summary.json",{"reviewed":len(m["comparisons"]),"staged":len(approved),"changed_this_run":changed,"held_for_review":len(skipped),"staged_pack":str(pack),"canonical_source_modified":False})
    return len(approved),len(skipped)

def publish(out):
    """Promote validated decisions to the canonical pack after exact snapshot checks."""
    out=Path(out).resolve(); m=json.loads((out/"manifest.json").read_text()); source=Path(m["source"])
    if {p.name:sha(p) for p in source.glob("*.json")}!=m["source_hashes"]:
        raise ValueError("canonical source changed since prepare; refusing to publish")
    cp=out/"decisions.json"
    if cp.exists(): decisions=json.loads(cp.read_text())
    else:
        decisions={}
        workers=sorted(out.glob("worker-*/decisions.json"))
        if not workers: raise ValueError("no review checkpoints found")
        for worker in workers:
            part=json.loads(worker.read_text())
            if set(decisions)&set(part): raise ValueError("overlapping review checkpoints")
            decisions.update(part)
    decisions=validate(list(decisions.values()),{r["id"] for r in m["comparisons"]})
    updates={}
    for r in m["comparisons"]:
        d=decisions[r["id"]]; evidence={e["id"] for e in r["french_evidence"]}
        if not (d["confidence"]=="high" and d["decision"]!="uncertain" and d["evidence_ids"] and set(d["evidence_ids"])<=evidence and d["final_fa"] in (r["old_fa"],r["new_fa"]) and gen.valid_fa(d["final_fa"])): continue
        updates.setdefault(r["shard"],[]).append((r,d))
    changed=0
    for shard,items in updates.items():
        p=source/shard; data=json.loads(p.read_text(encoding="utf-8")); shard_changed=0
        for r,d in items:
            sense=data["entries"][r["entry_index"]][7][r["sense_index"]]
            if norm(sense[0])!=norm(r["en"]): raise ValueError(f"source sense changed: {r['id']}")
            if norm(sense[1])==norm(d["final_fa"]): continue
            if norm(sense[1])!=norm(r["fa"]): raise ValueError(f"source translation changed: {r['id']}")
            sense[1]=d["final_fa"]; changed+=1; shard_changed+=1
        if shard_changed:
            dump(p,data)
    if changed:
        builder=source.parent.parent/"tools"/"build.py"
        subprocess.run([sys.executable,str(builder),"--refresh-reverse-shards","--output",str(source)],check=True)
    dump(out/"publish-summary.json",{"reviewed":len(m["comparisons"]),"approved_decisions":sum(len(v) for v in updates.values()),"canonical_senses_changed":changed,"canonical_source":str(source),"reverse_index_refreshed":bool(changed)})
    return changed

def main():
    p=argparse.ArgumentParser(description=__doc__); sub=p.add_subparsers(dest="cmd",required=True)
    q=sub.add_parser("prepare"); q.add_argument("audit_tsv"); q.add_argument("source_pack"); q.add_argument("french_wiktionary_gz"); q.add_argument("out")
    q=sub.add_parser("review"); q.add_argument("out"); q.add_argument("--batch-size",type=int,default=30); q.add_argument("--shard",default="0/1",help="i/n: independent resumable review worker")
    q=sub.add_parser("apply"); q.add_argument("out")
    q=sub.add_parser("publish"); q.add_argument("out",help="publish only after hash-checked review; writes the canonical source pack")
    a=p.parse_args()
    if a.cmd=="prepare":
        n,e=prepare(a.audit_tsv,Path(a.source_pack),Path(a.french_wiktionary_gz),a.out); print(f"prepared={n} with_french_evidence={e}")
    elif a.cmd=="review": print(f"reviewed={review(a.out,a.batch_size,tuple(map(int,a.shard.split("/"))))}")
    elif a.cmd=="apply":
        n,h=apply(a.out); print(f"staged={n} held_for_review={h}")
    else: print(f"canonical_senses_changed={publish(a.out)}")
if __name__=="__main__":
    try: main()
    except Exception as e: print(str(e),file=sys.stderr); sys.exit(1)

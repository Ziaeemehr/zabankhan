#!/usr/bin/env python3
"""Generate and stage judged Persian translations for a small v2 pack slice."""
import csv
import hashlib
import json
import os
import re
import shutil
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import gen_persian_meanings as gen
import check_meanings as judge

N_WORKERS = 3
LIMIT = 500


def dump(path, value):
    path = Path(path); path.parent.mkdir(parents=True, exist_ok=True); tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    os.replace(tmp, path)


def source_files(source):
    source = Path(source)
    index = json.loads((source / "index.json").read_text())
    keys = index["shards"]
    if len(keys) != len(set(keys)) or any(not re.fullmatch(r"[a-z_]+", k) for k in keys):
        raise ValueError("unsafe or duplicate shard names")
    return [source / f"{key}.json" for key in keys]


def hashes(source):
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in Path(source).glob("*.json")}


def load_pack(source):
    rows=[]
    for path in source_files(source):
        data=json.loads(path.read_text(encoding="utf-8"))
        for i, entry in enumerate(data["entries"]):
            rows.append((path.name, i, entry))
    return rows


def select_entries(rows, limit=LIMIT, start=0):
    best={}
    for shard, i, e in rows:
        word=e[1]
        if word not in best or e[0] < best[word][2][0]: best[word]=(shard,i,e)
    words=[x[0] for x in sorted(best.items(), key=lambda kv:(kv[1][2][0],kv[0]))[start:limit]]
    selected=set(words)
    return [(s,i,e) for s,i,e in rows if e[1] in selected]


def make_id(shard, entry_index, sense_index): return f"{shard}:{entry_index}:{sense_index}"


def build_inputs(entries):
    out=[]
    for shard, ei, e in entries:
        for si,sense in enumerate(e[7]):
            if not isinstance(sense,list) or len(sense)<5: raise ValueError("malformed sense")
            ex=sense[4][0] if sense[4] else []
            out.append({"id":make_id(shard,ei,si),"word":e[1],"pos":e[2],"gender":e[5] or "","en":sense[0],"example":ex[0] if ex else "","fa_context":sense[1]})
    return out


def validate_items(items, expected, kind):
    if not isinstance(items,list): raise ValueError("items must be a list")
    got={}
    for x in items:
        if not isinstance(x,dict) or not isinstance(x.get("id"),str) or x["id"] in got: raise ValueError("duplicate or malformed response ID")
        got[x["id"]]=x
    if set(got)!=set(expected): raise ValueError(f"response IDs mismatch: missing {sorted(set(expected)-set(got))[:5]}, extra {sorted(set(got)-set(expected))[:5]}")
    for ident,x in got.items():
        if kind=="gen":
            if set(x)!={"id","fa","en_short","confidence"} or (x["fa"] is not None and not isinstance(x["fa"],str)) or (x["en_short"] is not None and not isinstance(x["en_short"],str)) or x["confidence"] not in ("high","low"):
                raise ValueError("malformed generation fields")
        elif set(x)!={"id","verdict"} or x["verdict"] not in ("ok","acceptable","wrong"):
            raise ValueError("malformed judge fields")
    return got


def prepare(source, out, limit=LIMIT, start=0):
    source=Path(source).resolve(); out=Path(out).resolve()
    if out==source or source in out.parents: raise ValueError("OUT must be outside SOURCE")
    if out.exists():
        manifest=json.loads((out/"manifest.json").read_text())
        if manifest["source"]!=str(source) or manifest["hashes"]!=hashes(source):
            raise ValueError("existing run does not match SOURCE")
        return
    snapshot=hashes(source)
    entries=select_entries(load_pack(source),limit,start); inputs=build_inputs(entries)
    out.mkdir(parents=True); shutil.copytree(source,out/"pack")
    if hashes(source)!=snapshot: raise ValueError("source changed while preparing")
    manifest={"source":str(source),"hashes":snapshot,"inputs":inputs,"workers":N_WORKERS,"rank_start":start,"rank_end":limit}
    dump(out/"manifest.json",manifest)
    # Keep whole entries together by assigning every sense for an entry to one shard.
    groups={}
    for item in inputs: groups.setdefault(item["id"].rsplit(":",1)[0],[]).append(item)
    chunks=[[] for _ in range(N_WORKERS)]
    for n,group in enumerate(groups.values()): chunks[n%N_WORKERS].extend(group)
    for n,chunk in enumerate(chunks): dump(out/f"worker-{n}/inputs.json",chunk)


def retry_call(fn):
    for attempt in range(3):
        try: return fn()
        except Exception as e:
            if "quota" in str(e).lower() or "limit" in str(e).lower(): raise
            if attempt==2: raise
            time.sleep(2**attempt)


def ask_validated(prompt, schema, ids, kind, usage):
    def call():
        result=gen.ask_codex(prompt,schema,usage)
        try:
            return validate_items(result.get("items"),ids,kind)
        except ValueError:
            dump(Path(usage).with_suffix(".invalid.json"),result)
            raise
    return retry_call(call)


def worker(out, index):
    if index not in range(N_WORKERS): raise ValueError("worker index must be 0..2")
    out=Path(out).resolve(); work=out/f"worker-{index}"; work.mkdir(exist_ok=True); (work/"content-tools/out").mkdir(parents=True,exist_ok=True)
    manifest=json.loads((out/"manifest.json").read_text()); inputs=json.loads((work/"inputs.json").read_text())
    gpath=work/"generated.json"; jpath=work/"judged.json"
    generated=json.loads(gpath.read_text()) if gpath.exists() else {}
    if generated:
        validate_items(list(generated.values()), set(generated), "gen")
        if not set(generated) <= {x["id"] for x in inputs}: raise ValueError("unexpected checkpoint IDs")
    for start in range(0,len(inputs),30):
        batch=inputs[start:start+30]; todo=[x for x in batch if x["id"] not in generated]
        if not todo: continue
        got=ask_validated(gen.PROMPT+"\n".join(json.dumps(x,ensure_ascii=False) for x in todo),gen.SCHEMA,{x["id"] for x in todo},"gen",str(work/"content-tools/out/generate.jsonl"))
        generated.update(got); dump(gpath,generated)
    judged=json.loads(jpath.read_text()) if jpath.exists() else {}
    for start in range(0,len(inputs),30):
        batch=[x for x in inputs[start:start+30] if x["id"] in generated and x["id"] not in judged and gen.valid_fa(generated[x["id"]]["fa"]) and generated[x["id"]]["confidence"]=="high"]
        if not batch: continue
        prompt_items=[{"id":x["id"],"word":x["word"],"pos":x["pos"],"en":x["en"],"fa":generated[x["id"]]["fa"]} for x in batch]
        got=ask_validated(judge.PROMPT+"\n".join(json.dumps(x,ensure_ascii=False) for x in prompt_items),judge.JUDGE_SCHEMA,{x["id"] for x in batch},"judge",str(work/"content-tools/out/judge.jsonl"))
        judged.update(got); dump(jpath,judged)
    if set(generated)!={x["id"] for x in inputs}: raise ValueError("generation incomplete")
    approved={i for i,v in judged.items() if v["verdict"]=="ok" and gen.valid_fa(generated[i]["fa"]) and generated[i]["confidence"]=="high"}
    dump(work/"complete.json",{"hashes":manifest["hashes"],"approved":sorted(approved),"generated":generated,"judged":judged})


def merge(out):
    out=Path(out).resolve(); m=json.loads((out/"manifest.json").read_text()); src=Path(m["source"])
    if hashes(src)!=m["hashes"]: raise ValueError("source pack changed")
    approvals={}; generated={}; judged={}
    expected={x["id"] for x in m["inputs"]}
    for n in range(N_WORKERS):
        work=out/f"worker-{n}"; marker=work/"complete.json"
        if not marker.exists(): raise ValueError("worker incomplete")
        w=json.loads(marker.read_text())
        if w["hashes"]!=m["hashes"]: raise ValueError("worker source hash mismatch")
        ids={x["id"] for x in json.loads((work/"inputs.json").read_text())}
        if set(generated) & ids: raise ValueError("overlapping worker inputs")
        g=validate_items(list(w["generated"].values()), ids, "gen")
        eligible={i for i,v in g.items() if gen.valid_fa(v["fa"]) and v["confidence"]=="high"}
        j=validate_items(list(w["judged"].values()), eligible, "judge")
        approved={i for i in eligible if j[i]["verdict"]=="ok"}
        if set(w["approved"])!=approved: raise ValueError("invalid worker approvals")
        approvals.update({i:g[i]["fa"].strip() for i in approved})
        generated.update(g); judged.update(j)
    if set(generated)!=expected: raise ValueError("incomplete worker coverage")
    rows=load_pack(src); byfile={}; originals={}
    before=sum(bool(s[1].strip()) for _,_,e in rows for s in e[7]); changed=0
    for shard,i,e in rows:
        for si,sense in enumerate(e[7]):
            ident=make_id(shard,i,si)
            if ident in expected: originals[ident]=sense[1]
            if ident in approvals:
                changed += sense[1] != approvals[ident]
                sense[1]=approvals[ident]
        byfile.setdefault(shard,[]).append(e)
    if set(originals)!=expected: raise ValueError("source IDs mismatch")
    pack=out/"pack"
    for shard,entries in byfile.items():
        raw=json.loads((src/shard).read_text())
        if raw["entries"]!=entries:
            raw["entries"]=entries; dump(pack/shard,raw)
        else:
            shutil.copyfile(src/shard,pack/shard)
    idx=json.loads((src/"index.json").read_text())
    idx["version"]=max(int(time.time()),int(idx["version"])+1)
    idx["persian"]=sum(bool(s[1].strip()) for _,_,e in rows for s in e[7])
    dump(pack/"index.json",idx)
    # Reuse the pack builder so Persian search matches the changed forward meanings.
    builder=Path.home()/"git/zabankhan-dict/tools/build.py"
    if idx.get("reverse"):
        import subprocess
        subprocess.run([sys.executable,str(builder),"--refresh-reverse-shards","--output",str(pack)],check=True)
    oversized=[p.name for p in pack.glob("*.json") if p.name!="index.json" and p.stat().st_size>999_999]
    if oversized: raise ValueError(f"oversized staged shards: {oversized}")
    after=sum(bool(s[1].strip()) for _,_,e in rows for s in e[7])
    report={"selected_words":len({x["word"] for x in m["inputs"]}),
            "model":"gpt-6-luna","effort":"low","prompt_version":gen.PROMPT_VERSION,
            "entries":len({x["id"].rsplit(":",1)[0] for x in m["inputs"]}),
            "rank_start":m.get("rank_start",0),"rank_end":m.get("rank_end",0),
            "cumulative_headwords":m.get("rank_end",len({x["word"] for x in m["inputs"]})),
            "senses":len(expected),"generated":len(generated),"passed":len(approvals),
            "rejected":len(expected)-len(approvals),"changed":changed,
            "previously_empty":sum(not originals[i].strip() for i in approvals),
            "selected_coverage_before":sum(bool(v.strip()) for v in originals.values()),
            "selected_coverage_after":sum(bool(approvals.get(i,v).strip()) for i,v in originals.items()),
            "verdicts":{k:sum(v["verdict"]==k for v in judged.values()) for k in ("ok","acceptable","wrong")},
            "coverage_before":before,"coverage_after":after}
    dump(out/"report.json",report)
    with (out/"report.tsv").open("w",encoding="utf-8",newline="") as f:
        w=csv.writer(f,delimiter="\t"); w.writerow(["word","pos","english","old_fa","proposed_fa","final_fa","confidence","verdict"])
        for x in m["inputs"]:
            ident=x["id"]; orig=originals[ident]
            w.writerow([x["word"],x["pos"],x["en"],orig,generated[ident]["fa"],approvals.get(ident,orig),generated[ident]["confidence"],judged.get(ident,{}).get("verdict","low_or_invalid")])


if __name__=="__main__":
    try:
        if len(sys.argv)==4 and sys.argv[1]=="prepare": prepare(sys.argv[2],sys.argv[3])
        elif len(sys.argv)==6 and sys.argv[1]=="prepare": prepare(sys.argv[2],sys.argv[3],int(sys.argv[4]),int(sys.argv[5]))
        elif len(sys.argv)==4 and sys.argv[1]=="worker": worker(Path(sys.argv[2]),int(sys.argv[3]))
        elif len(sys.argv)==3 and sys.argv[1]=="merge": merge(sys.argv[2])
        else: raise ValueError("usage: prepare SOURCE OUT | worker OUT INDEX | merge OUT")
    except Exception as exc:
        print(str(exc),file=sys.stderr); sys.exit(1)

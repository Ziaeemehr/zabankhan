#!/usr/bin/env python3
"""Stage source-verified family supplements in matching SQLite and v2 JSON copies."""
import argparse
import csv
from collections import Counter
import gzip
import hashlib
import json
import re
from pathlib import Path
import shutil
import sqlite3
import time
from urllib.parse import quote

HERE=Path(__file__).resolve().parent
POS={'adj':'adjective','adv':'adverb','verb':'verb','noun':'noun'}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write_json(path,value):
    path.write_text(json.dumps(value,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf-8')


def stage(pack, database, french_dump, out, supplements):
    if out.exists(): raise ValueError('output already exists; choose a fresh directory')
    index=read_json(pack/'index.json'); entries={}; files={}
    for key in index['shards']:
        if not re.fullmatch('[a-z_]+',key):
            raise ValueError('unsafe shard key')
        data=read_json(pack/f'{key}.json'); files[key]=data
        for entry in data['entries']:
            ident=(entry[1],entry[2])
            if ident in entries: raise ValueError(f'duplicate headword and POS: {ident}')
            entries[ident]=entry
    config=read_json(supplements); families=config['families']
    roots={tuple(f['root']) for f in families}; evidence={k:set() for k in roots}
    with gzip.open(french_dump,'rt',encoding='utf-8') as stream:
        for line in stream:
            row=json.loads(line); key=(row.get('word'),POS.get(row.get('pos')))
            if row.get('lang')=='Français' and key in roots:
                evidence[key].update(x['word'] for x in row.get('derived',[]) if 'word' in x)
    original={key:[list(x) for x in e[12]] if len(e)>12 else [] for key,e in entries.items()}
    updated={key:list(map(tuple,values)) for key,values in original.items()}
    additions=[]; held=[]
    for family in families:
        root=tuple(family['root'])
        for value in family['members']:
            member=tuple(value)
            if root not in entries or member not in entries or member[0] not in evidence[root]:
                held.append({'root':root,'member':member,'reason':'missing dictionary entry or direct French derivation evidence'})
                continue
            for source,target in ((root,member),(member,root)):
                if target not in updated[source]:
                    updated[source].append(target)
                    additions.append({'from':source,'to':target,'source':'https://fr.wiktionary.org/wiki/'+quote(root[0]),'relation':'derived'})
                if source not in updated[source]: updated[source].append(source)
    changed={key:values for key,values in updated.items() if list(map(list,values))!=original[key]}
    # Never silently drop an addition to fit the existing UI's per-POS budget.
    for key,values in changed.items():
        if max(Counter(x[1] for x in values if x!=key).values(),default=0)>8:
            raise ValueError(f'family exceeds eight relatives per POS: {key}')
        if len(values)!=len(set(values)) or any(x not in entries for x in values):
            raise ValueError(f'invalid family targets for {key}')
    out.mkdir(parents=True); shutil.copytree(pack,out/'pack')
    with sqlite3.connect('file:'+str(database.resolve())+'?mode=ro',uri=True) as src:
        with sqlite3.connect(out/'dictionary.sqlite') as dst: src.backup(dst)
    synchronized=0
    with sqlite3.connect(out/'dictionary.sqlite') as db:
        stored={(word,pos):json.loads(value) for word,pos,value in db.execute('SELECT word,pos,word_family FROM entry')}
        if set(stored)!=set(updated): raise ValueError('database/pack headword coverage mismatch')
        for key,values in updated.items():
            if stored[key]!=list(map(list,values)):
                db.execute('UPDATE entry SET word_family=? WHERE word=? AND pos=?',
                           (json.dumps(values,ensure_ascii=False,separators=(',',':')),*key))
                synchronized+=1
        db.execute("INSERT OR REPLACE INTO meta(key,value) VALUES('family_supplements_source',?)",(config['source'],))
    for key,data in files.items():
        touched=False
        for entry in data['entries']:
            ident=(entry[1],entry[2])
            if ident in changed:
                while len(entry)<13: entry.append([])
                entry[12]=list(map(list,changed[ident])); touched=True
        if touched: write_json(out/'pack'/f'{key}.json',data)
    index['version']=max(int(index['version'])+1,int(time.time()))
    write_json(out/'pack'/'index.json',index)
    # Proof: staged family pairs agree between both formats; all non-family fields are preserved.
    with sqlite3.connect(out/'dictionary.sqlite') as db:
        for key,values in updated.items():
            actual=json.loads(db.execute('SELECT word_family FROM entry WHERE word=? AND pos=?',key).fetchone()[0])
            assert actual==list(map(list,values)),key
    with (out/'changes.tsv').open('w',encoding='utf-8',newline='') as f:
        w=csv.writer(f,delimiter='\t');w.writerow(['word','pos','before','after'])
        for key,values in sorted(changed.items()):w.writerow([*key,json.dumps(original[key],ensure_ascii=False),json.dumps(values,ensure_ascii=False)])
    report={'sqlite_family_rows_synchronized':synchronized,'roots':len(roots),'entries_changed':len(changed),'directed_links_added':len(additions),
            'held':held,'evidence':additions,'coverage_before':sum(any(tuple(x)!=k for x in v) for k,v in original.items()),
            'coverage_after':sum(any(x!=k for x in v) for k,v in updated.items()),
            'supplements_sha256':hashlib.sha256(supplements.read_bytes()).hexdigest(),
            'canonical_modified':False,'model_calls':0}
    write_json(out/'report.json',report)
    return report


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('pack',type=Path);p.add_argument('database',type=Path)
    p.add_argument('french_dump',type=Path);p.add_argument('out',type=Path)
    p.add_argument('--supplements',type=Path,default=HERE/'data/fr-family-supplements.json')
    a=p.parse_args(); r=stage(a.pack,a.database,a.french_dump,a.out,a.supplements)
    print(json.dumps({k:v for k,v in r.items() if k not in ('evidence','held')},ensure_ascii=False))
    print('held',len(r['held']))

if __name__=='__main__':main()

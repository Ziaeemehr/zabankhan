#!/usr/bin/env python3
"""Stage source-verified family supplements in matching SQLite and v2 JSON copies."""
import argparse
import csv
from collections import Counter, defaultdict
from contextlib import closing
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


def affix_evidence(english_dump, entries):
    """Index explicit French affix analyses by base spelling and derived lemma/POS."""
    evidence = defaultdict(set)
    exact = set()
    with gzip.open(english_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            row = json.loads(line)
            target = (row.get('word'), POS.get(row.get('pos')))
            if row.get('lang_code') != 'fr' or target not in entries:
                continue
            if not any('form-of' not in sense.get('tags', ()) and not sense.get('form_of')
                       for sense in row.get('senses', ())):
                continue
            for template in row.get('etymology_templates', ()):
                if template['name'] not in {'affix', 'af', 'prefix', 'pre', 'suffix', 'suf',
                                            'surface analysis', 'surf'}:
                    continue
                args = template['args']
                if args.get('1') != 'fr' or any(args.get(f'lang{i}', 'fr') != 'fr' for i in (1, 2)):
                    continue
                parts = (args.get('2', ''), args.get('3', ''))
                if args.get('4') or sum(part.startswith('-') or part.endswith('-') for part in parts) != 1:
                    continue
                for base in parts:
                    if base.isalpha():
                        evidence[base, target[0]].add(target)
                        # Standalone evidence requires a literal concatenation in an
                        # explicit derivation template, excluding surface analyses.
                        left, right = parts
                        valid_affix = ((left.endswith('-') and left[:-1].isalpha() and right == base)
                                       or (right.startswith('-') and right[1:].isalpha() and left == base))
                        left, right = left.rstrip('-'), right.lstrip('-')
                        if (template['name'] not in {'surface analysis', 'surf'} and valid_affix
                                and target[0] in {left + right, left + '-' + right}):
                            exact.add((base, target))
    return evidence, exact


# (Infinitive ending, derivative ending, derivative POS).
VERB_SUFFIX_RULES = (
    ('er', 'age', 'noun'), ('er', 'ement', 'noun'), ('er', 'ation', 'noun'),
    ('er', 'eur', 'noun'), ('er', 'euse', 'noun'), ('er', 'able', 'adjective'),
    ('ir', 'issement', 'noun'), ('ir', 'issable', 'adjective'),
)
VERB_PREFIX_RULES = ('re', 'ré', 'dé', 'dés', 'pré', 'sur', 'sous', 'contre')


def verb_derivative_rules(infinitive):
    """Propose exact spellings and POS for productive French verb derivatives."""
    for ending, suffix, pos in VERB_SUFFIX_RULES:
        if infinitive.endswith(ending) and len(infinitive) > len(ending):
            yield (infinitive[:-len(ending)] + suffix, pos), f'-{ending} → -{suffix}'
    for prefix in VERB_PREFIX_RULES:
        for separator in ('', '-'):
            yield (prefix + separator + infinitive, 'verb'), f'{prefix}- + infinitive'


# Rules generate candidates only. A matching source citation is required.
# Source POS, source ending (empty for append), target ending, target POS.
DIVERSE_SUFFIX_RULES = {
    'verb': (
        ('er', 'ance', 'noun'), ('er', 'ateur', 'noun'), ('er', 'atrice', 'noun'),
        ('er', 'ion', 'noun'), ('ir', 'ition', 'noun'),
        ('er', 'ant', 'adjective'), ('ir', 'issant', 'adjective'),
        ('er', 'atif', 'adjective'), ('er', 'ible', 'adjective'),
    ),
    'adjective': (
        ('', 'ment', 'adverb'), ('e', 'ement', 'adverb'), ('if', 'ivement', 'adverb'),
        ('eux', 'eusement', 'adverb'), ('ant', 'amment', 'adverb'), ('ent', 'emment', 'adverb'),
        ('', 'ité', 'noun'), ('e', 'ité', 'noun'), ('', 'esse', 'noun'),
        ('', 'eur', 'noun'), ('if', 'ivité', 'noun'), ('eux', 'osité', 'noun'),
        ('', 'iser', 'verb'), ('e', 'iser', 'verb'), ('', 'ifier', 'verb'),
        ('e', 'ifier', 'verb'), ('', 'ir', 'verb'), ('e', 'ir', 'verb'),
    ),
    'noun': (
        ('', 'ique', 'adjective'), ('e', 'ique', 'adjective'),
        ('', 'al', 'adjective'), ('e', 'al', 'adjective'),
        ('', 'aire', 'adjective'), ('e', 'aire', 'adjective'),
        ('', 'eux', 'adjective'), ('e', 'eux', 'adjective'), ('', 'ien', 'adjective'),
        ('', 'er', 'verb'), ('e', 'er', 'verb'),
        ('', 'iser', 'verb'), ('e', 'iser', 'verb'),
        ('', 'ifier', 'verb'), ('e', 'ifier', 'verb'),
    ),
}


def diverse_derivative_rules(word, pos):
    for ending, suffix, target_pos in DIVERSE_SUFFIX_RULES.get(pos, ()):
        if word.endswith(ending) and len(word) > len(ending):
            stem = word.removesuffix(ending)
            rule = f'-{ending} → -{suffix}' if ending else f'+ -{suffix}'
            yield (stem + suffix, target_pos), rule


def coverage(families):
    by_pos = defaultdict(Counter)
    for key, relatives in families.items():
        count = len(set(map(tuple, relatives)) - {key})
        by_pos[key[1]][str(min(count, 2))] += 1
    return {pos: {bucket: counts[bucket] for bucket in ('0', '1', '2')}
            for pos, counts in sorted(by_pos.items())}


def family_exclusions():
    path = HERE.parent / 'composeApp/src/commonMain/composeResources/files/fr/lexicon/dictionary_family_exclusions.tsv'
    pairs = set()
    for line in path.read_text(encoding='utf-8').splitlines():
        if line and not line.startswith('#'):
            word, pos, relative, relative_pos = line.split('\t')
            pairs.add(frozenset(((word, pos), (relative, relative_pos))))
    return pairs


def stage(pack, database, french_dump, out, supplements, english_dump=None, *, rich_families=False,
          approved_two_hop=None):
    if rich_families and english_dump is None:
        raise ValueError('rich family enrichment requires the English Wiktionary dump')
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
    roots = {tuple(family['root']) for family in families}
    evidence = defaultdict(set)
    automatic = {}
    analyses, exact_analyses = affix_evidence(english_dump, entries) if english_dump else ({}, set())
    base_keys = {key[0]: key for key in entries}
    spellings = Counter(word for word, _ in entries)
    candidates = set()
    rule_candidates = {}
    diverse_candidates = {}
    with gzip.open(french_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            row = json.loads(line)
            key = (row.get('word'), POS.get(row.get('pos')))
            if row.get('lang') != 'Français':
                continue
            if key in roots:
                evidence[key].update(x['word'] for x in row.get('derived', ()) if 'word' in x)
            if (not english_dump or key not in entries or spellings[key[0]] != 1
                    or not key[0].isalpha() or 'form-of' in row.get('tags', ())):
                continue
            attested = {term.get('word') for term in row.get('derived', ())}
            for target, rule in diverse_derivative_rules(*key):
                if target in entries and target[0] in attested and spellings[target[0]] == 1:
                    diverse_candidates[key, target] = rule
            if key[1] == 'verb':
                for target, rule in verb_derivative_rules(key[0]):
                    if target in entries and target[0] in attested and spellings[target[0]] == 1:
                        rule_candidates[key, target] = rule
            for term in row.get('derived', ()):
                word = term.get('word', '')
                targets = analyses.get((key[0], word), ())
                if len(targets) == 1 and word != key[0]:
                    candidates.add((key, next(iter(targets))))

    original = {key: entry[12] if len(entry) > 12 else [] for key, entry in entries.items()}
    updated = {key: list(map(tuple, values)) for key, values in original.items()}
    additions = []
    held = []
    reviewed_proof = {}

    def add_pair(root, member, relation='derived', automatic_link=False):
        for source, target in ((root, member), (member, root)):
            if target not in updated[source]:
                updated[source].append(target)
                record = {'from': source, 'to': target,
                          'source': 'https://fr.wiktionary.org/wiki/' + quote(root[0]),
                          'relation': relation}
                if relation == 'reviewed-two-hop':
                    record.update(reviewed_proof[root, member])
                elif relation == 'verb-rule':
                    record['rule'] = rule_candidates[root, member]
                elif relation == 'diverse-rule':
                    record['rule'] = diverse_candidates[root, member]
                elif automatic_link:
                    record['affix_source'] = 'https://en.wiktionary.org/wiki/' + quote(member[0]) + '#French'
                    if relation == 'exact-affix':
                        record['source'] = record['affix_source']
                additions.append(record)
            if source not in updated[source]:
                updated[source].append(source)

    for family in families:
        root = tuple(family['root'])
        for value in family['members']:
            member = tuple(value)
            if root not in entries or member not in entries or member[0] not in evidence[root]:
                held.append({'root': root, 'member': member,
                             'reason': 'missing dictionary entry or direct French derivation evidence'})
                continue
            add_pair(root, member)

    if english_dump:
        excluded = family_exclusions()
        degree = {key: len(set(values) - {key}) for key, values in updated.items()}
        pos_counts = {key: Counter(pos for word, pos in values if (word, pos) != key)
                      for key, values in updated.items()}

        def fill_families(pairs, relation, threshold=None, *, require_new_pos=True):
            ordered = sorted(pairs, key=lambda pair: (
                not any(key[1] == 'verb' and (threshold is None or degree[key] <= threshold)
                        for key in pair),
                -min(entries[key][3] for key in pair), pair))
            for root, member in ordered:
                if threshold is not None:
                    relevant = (key for key in (root, member) if relation == 'derived' or key[1] == 'verb')
                    if not any(degree[key] <= threshold for key in relevant):
                        continue
                if frozenset((root, member)) in excluded:
                    continue
                missing = [(a, b) for a, b in ((root, member), (member, root)) if b not in updated[a]]
                if not missing or any(pos_counts[a][b[1]] >= 8 for a, b in missing):
                    continue
                if threshold is None and require_new_pos and not any(pos_counts[a][b[1]] == 0 for a, b in missing):
                    continue
                add_pair(root, member, relation, automatic_link=True)
                for source, target in missing:
                    degree[source] += 1
                    pos_counts[source][target[1]] += 1
                automatic[root, member] = len(missing)
        exact_verb_pairs = {
            (base_keys[base], target) for base, target in exact_analyses
            if spellings[base] == 1 and len(analyses[base, target[0]]) == 1
            and base != target[0] and 'verb' in (base_keys[base][1], target[1])
        } - candidates
        sources = (
            (candidates, 'derived'),
            (exact_verb_pairs, 'exact-affix'),
            (rule_candidates.keys() - candidates - exact_verb_pairs, 'verb-rule'),
        )
        # Preserve the priority of the existing sparse-family passes.
        for pairs, relation in sources:
            fill_families(pairs, relation, threshold=0)
            fill_families(pairs, relation, threshold=1)

        # A family can acquire its third relative using the same evidence.
        for pairs, relation in sources:
            fill_families(pairs, relation, threshold=2)
        # Fill missing parts of speech even for families that already have three relatives.
        all_sources = (*sources, (
            diverse_candidates.keys() - candidates - exact_verb_pairs - rule_candidates.keys(), 'diverse-rule',
        ))
        for pairs, relation in all_sources:
            fill_families(pairs, relation)

        # Keep coverage and variety from the earlier passes before filling remaining slots.
        if rich_families:
            for pairs, relation in all_sources:
                fill_families(pairs, relation, require_new_pos=False)
    if approved_two_hop is not None:
        approval = read_json(approved_two_hop)
        if approval['status'] != 'approved-for-next-release':
            raise ValueError('two-hop manifest requires release approval')
        excluded = family_exclusions()
        for item in approval['pairs']:
            root, pivot, member = (tuple(item[field]) for field in ('headword', 'via', 'relative'))
            route = ((root, pivot), (pivot, member), (root, member))
            if (len({root, pivot, member}) != 3 or any(head not in entries for head in (root, pivot, member))
                    or any(frozenset(edge) in excluded for edge in route)
                    or any(b not in updated[a] or a not in updated[b] for a, b in route[:2])):
                raise ValueError(f'approved two-hop route no longer valid: {root}, {pivot}, {member}')
            sources = item['sources']
            if len(sources) != 2 or not all(url.startswith('https://') for url in sources):
                raise ValueError(f'missing citations for approved two-hop route: {root}, {pivot}, {member}')
            reviewed_proof[root, member] = {'via': pivot, 'source': sources[0], 'second_source': sources[1]}
            add_pair(root, member, 'reviewed-two-hop')

    changed={key:values for key,values in updated.items() if list(map(list,values))!=original[key]}
    # Reviewed supplements must also fit the per-POS budget.
    for key,values in changed.items():
        if max(Counter(x[1] for x in values if x!=key).values(),default=0)>8:
            raise ValueError(f'family exceeds eight relatives per POS: {key}')
        if len(values)!=len(set(values)) or any(x not in entries for x in values):
            raise ValueError(f'invalid family targets for {key}')
    with closing(sqlite3.connect(database.resolve().as_uri() + '?mode=ro', uri=True)) as src:
        src.execute('BEGIN')
        stored = {(word, pos): json.loads(value)
                  for word, pos, value in src.execute('SELECT word,pos,word_family FROM entry')}
        if set(stored) != set(updated):
            raise ValueError('database/pack headword coverage mismatch')
        out.mkdir(parents=True)
        shutil.copytree(pack, out/'pack')
        with closing(sqlite3.connect(out/'dictionary.sqlite')) as dst:
            src.backup(dst)
    synchronized = 0
    with closing(sqlite3.connect(out/'dictionary.sqlite')) as db, db:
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
    with closing(sqlite3.connect(out/'dictionary.sqlite')) as db:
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
            'canonical_modified':False,'model_calls':0,'rich_families':rich_families,
            'automatic_pairs_added':len(automatic),'automatic_directed_links_added':sum(automatic.values()),
            'coverage_by_pos_before':coverage(original),'coverage_by_pos_after':coverage(updated)}
    write_json(out/'report.json',report)
    return report


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('pack',type=Path);p.add_argument('database',type=Path)
    p.add_argument('french_dump',type=Path);p.add_argument('out',type=Path)
    p.add_argument('--supplements',type=Path,default=HERE/'data/fr-family-supplements.json')
    p.add_argument('--english-dump', type=Path, help='Enable automatic discovery using English Wiktionary French affix templates')
    p.add_argument('--approved-two-hop', type=Path, help='Apply an approved reviewed two-hop manifest')
    p.add_argument('--rich-families', action='store_true',
                   help='Also add supported relatives within POS categories already present')
    a=p.parse_args()
    if a.rich_families and not a.english_dump:
        p.error('--rich-families requires --english-dump')
    r=stage(a.pack,a.database,a.french_dump,a.out,a.supplements,a.english_dump, rich_families=a.rich_families,
              approved_two_hop=a.approved_two_hop)
    print(json.dumps({k:v for k,v in r.items() if k not in ('evidence','held')},ensure_ascii=False))
    print('held',len(r['held']))

if __name__=='__main__':main()

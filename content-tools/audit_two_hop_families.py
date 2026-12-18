#!/usr/bin/env python3
"""Report missing-POS family candidates using one existing edge and one sourced edge."""
import argparse
from collections import Counter, defaultdict
from contextlib import closing
import gzip
import json
from pathlib import Path
import sqlite3
from urllib.parse import quote

from complete_word_families import POS, family_exclusions, read_json


def pair(a, b):
    return frozenset((a, b))


def read_families(path, excluded):
    with closing(sqlite3.connect(path.resolve().as_uri() + '?mode=ro', uri=True)) as db:
        rows = list(db.execute('SELECT word,pos,frequency,word_family FROM entry'))
    frequency = {(word, pos): freq for word, pos, freq, _ in rows}
    return {
        key: {target for target in map(tuple, json.loads(family))
              if target in frequency and target != key and pair(key, target) not in excluded}
        for word, pos, _, family in rows for key in [(word, pos)]
    }, frequency


def attest_existing_edges(french_dump, baseline):
    """Recover citations for reciprocal baseline edges that predate the staging report."""
    with gzip.open(french_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            row = json.loads(line)
            if row.get('lang') != 'Français' or 'form-of' in row.get('tags', ()):
                continue
            root = (row.get('word'), POS.get(row.get('pos')))
            if root not in baseline or not row.get('derived'):
                continue
            relatives = defaultdict(list)
            for relative in baseline[root]:
                relatives[relative[0]].append(relative)
            for item in row['derived']:
                matches = relatives[item.get('word')]
                if len(matches) != 1 or root not in baseline[matches[0]]:
                    continue
                target = matches[0]
                proof = {'relation': 'baseline-wiktionary-derived',
                         'source': 'https://fr.wiktionary.org/wiki/' + quote(root[0])}
                yield {'from': root, 'to': target, **proof}
                yield {'from': target, 'to': root, **proof}


def audit(baseline, enriched, frequency, evidence, excluded):
    if baseline.keys() != enriched.keys():
        raise ValueError('baseline and enriched headwords differ')
    sourced = defaultdict(dict)
    for record in evidence:
        pivot, target = tuple(record['from']), tuple(record['to'])
        if pivot not in enriched or target not in enriched[pivot]:
            if pair(pivot, target) in excluded:
                continue
            raise ValueError(f'evidence does not match enriched database: {pivot}, {target}')
        if pivot in enriched[target] and pair(pivot, target) not in excluded:
            sourced[pivot].setdefault(target, {key: value for key, value in record.items()
                                               if key not in ('from', 'to')})

    candidates = defaultdict(list)
    for headword, pivots in baseline.items():
        existing_pos = {pos for _, pos in enriched[headword]}
        for pivot in pivots & sourced.keys():
            if headword not in baseline[pivot] or len(baseline[pivot]) > 12:
                continue
            if pair(headword, pivot) in excluded or pivot not in enriched[headword]:
                continue
            for target, proof in sourced[pivot].items():
                if (target[1] in existing_pos or target == headword
                        or headword in enriched[target] or pair(headword, target) in excluded):
                    continue
                candidates[headword, target].append({
                    'via': pivot,
                    'first_leg': sourced[headword].get(pivot, {
                        'relation': 'baseline-family-membership', 'source': None,
                    }),
                    'second_leg': proof,
                })
    fully_cited = {edge for edge, paths in candidates.items()
                   if any(route['first_leg']['source'] for route in paths)}
    ordered = sorted(candidates, key=lambda edge: (edge not in fully_cited,
                                                   -frequency[edge[0]], -frequency[edge[1]], edge))
    return {
        'candidate_count': len(candidates),
        'both_legs_cited_count': len(fully_cited),
        'headword_count': len({headword for headword, _ in candidates}),
        'candidates_by_target_pos': dict(Counter(target[1] for _, target in ordered)),
        'candidates': [
            {'headword': headword, 'candidate': target,
             'paths': sorted(candidates[headword, target], key=lambda route: (route['first_leg']['source'] is None, route['via']))}
            for headword, target in ordered
        ],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('baseline', type=Path)
    parser.add_argument('enriched_directory', type=Path)
    parser.add_argument('french_dump', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    excluded = family_exclusions()
    baseline, frequency = read_families(args.baseline, excluded)
    enriched, _ = read_families(args.enriched_directory / 'dictionary.sqlite', excluded)
    evidence = read_json(args.enriched_directory / 'report.json')['evidence']
    evidence.extend(attest_existing_edges(args.french_dump, baseline))
    report = audit(baseline, enriched, frequency, evidence, excluded)
    with args.output.open('x', encoding='utf-8') as stream:
        json.dump(report, stream, ensure_ascii=False, indent=2)
        stream.write('\n')
    print({key: value for key, value in report.items() if key != 'candidates'})


if __name__ == '__main__':
    main()

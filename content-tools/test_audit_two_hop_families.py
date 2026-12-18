import gzip
import json
from pathlib import Path
import tempfile
import unittest

from audit_two_hop_families import attest_existing_edges, audit, pair


class TwoHopAuditTest(unittest.TestCase):
    def setUp(self):
        self.head = ('simplifier', 'verb')
        self.pivot = ('simple', 'adjective')
        self.target = ('simplement', 'adverb')
        self.base = {self.head: {self.pivot}, self.pivot: {self.head}, self.target: set()}
        self.rich = {self.head: {self.pivot}, self.pivot: {self.head, self.target},
                     self.target: {self.pivot}}
        self.freq = {self.head: 10, self.pivot: 30, self.target: 20}
        self.proof = {'from': self.pivot, 'to': self.target, 'source': 'fixture', 'relation': 'derived'}

    def test_records_pivot_and_distinguishes_the_evidence_on_each_leg(self):
        result = audit(self.base, self.rich, self.freq, [self.proof], set())
        candidate, = result['candidates']
        self.assertEqual((candidate['headword'], candidate['candidate']), (self.head, self.target))
        route, = candidate['paths']
        self.assertEqual(route['via'], self.pivot)
        self.assertIsNone(route['first_leg']['source'])
        self.assertEqual(result['both_legs_cited_count'], 0)
        self.assertEqual(route['second_leg']['source'], 'fixture')
        self.assertNotIn(self.target, self.rich[self.head])

    def test_marks_paths_with_two_cited_legs(self):
        first = {'from': self.head, 'to': self.pivot, 'source': 'first', 'relation': 'derived'}
        report = audit(self.base, self.rich, self.freq, [self.proof, first], set())
        self.assertEqual(report['both_legs_cited_count'], 1)
        self.assertEqual(report['candidates'][0]['paths'][0]['first_leg']['source'], 'first')

    def test_excluded_pair_blocks_either_leg_or_the_output_pair(self):
        for blocked in (pair(self.head, self.pivot), pair(self.pivot, self.target),
                        pair(self.head, self.target)):
            with self.subTest(blocked=blocked):
                self.assertEqual(audit(self.base, self.rich, self.freq, [self.proof], {blocked})
                                 ['candidate_count'], 0)

    def test_skips_existing_pos_and_one_way_pivots(self):
        other = ('autrement', 'adverb')
        rich = {**self.rich, self.head: {self.pivot, other}, other: {self.head}}
        baseline = {**self.base, other: set()}
        self.assertEqual(audit(baseline, rich, {**self.freq, other: 1}, [self.proof], set())
                         ['candidate_count'], 0)
        self.assertEqual(audit({**self.base, self.pivot: set()}, self.rich, self.freq, [self.proof], set())
                         ['candidate_count'], 0)

    def test_recovers_old_edges_with_direct_citation_only(self):
        row = {'word': 'simple', 'pos': 'adj', 'lang': 'Français',
               'derived': [{'word': 'simplement'}], 'related': [{'word': 'simplifier'}]}
        with tempfile.TemporaryDirectory() as directory:
            dump = Path(directory) / 'fr.gz'
            with gzip.open(dump, 'wt', encoding='utf-8') as stream:
                stream.write(json.dumps(row) + '\n')
            evidence = list(attest_existing_edges(dump, self.rich))
        self.assertEqual(len(evidence), 2)
        self.assertTrue(all(pair(e['from'], e['to']) == pair(self.pivot, self.target) for e in evidence))
        self.assertEqual(evidence[0]['source'], 'https://fr.wiktionary.org/wiki/simple')


if __name__ == '__main__':
    unittest.main()

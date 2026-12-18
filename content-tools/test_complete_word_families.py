from contextlib import closing
import gzip
import json
from pathlib import Path
import sqlite3
import tempfile
import unittest

from complete_word_families import affix_evidence, read_json, stage, write_json


def write_dump(path, rows):
    with gzip.open(path, 'wt', encoding='utf-8') as stream:
        for row in rows:
            stream.write(json.dumps(row) + '\n')


def french(word, pos, derived=(), **fields):
    return {'lang': 'Français', 'word': word, 'pos': pos,
            'derived': [{'word': target} for target in derived], **fields}


class FamilyStageTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.pack = self.root / 'pack'
        self.pack.mkdir()
        self.db = self.root / 'input #1.sqlite'
        self.fr = self.root / 'fr.gz'
        self.en = self.root / 'en.gz'
        self.supplements = self.root / 'supplements.json'
        write_json(self.pack / 'index.json', {'shards': ['a'], 'version': 1})
        write_json(self.supplements, {'source': 'fixture', 'families': []})
        write_dump(self.en, [])

    def create_pack(self, keys, families=None):
        families = families or {}
        rows = [[index, word, pos, 100-index, '', '', [], [['تعریف']], {}, [], '', '',
                 families.get((word, pos), [])] for index, (word, pos) in enumerate(keys)]
        write_json(self.pack / 'a.json', {'entries': rows})
        with closing(sqlite3.connect(self.db)) as db, db:
            db.execute('CREATE TABLE entry(word, pos, word_family, gloss, PRIMARY KEY(word, pos))')
            db.execute('CREATE TABLE meta(key PRIMARY KEY, value)')
            db.executemany('INSERT INTO entry VALUES(?, ?, ?, ?)',
                           ((row[1], row[2], json.dumps(row[12]), 'تعریف') for row in rows))

    def run_stage(self, name, english=True, rich=False):
        out = self.root / name
        report = stage(self.pack, self.db, self.fr, out, self.supplements,
                       self.en if english else None, rich_families=rich)
        rows = read_json(out / 'pack/a.json')['entries']
        with closing(sqlite3.connect(out / 'dictionary.sqlite')) as db:
            stored = {(w, p): (json.loads(f), g) for w, p, f, g in
                      db.execute('SELECT word,pos,word_family,gloss FROM entry')}
        for row, original in zip(rows, read_json(self.pack / 'a.json')['entries'], strict=True):
            self.assertEqual(row[:12], original[:12])
            self.assertEqual(stored[tuple(row[1:3])], (row[12], 'تعریف'))
        return report, {key: {tuple(r) for r in relatives} - {key}
                        for key, (relatives, _) in stored.items()}

    def test_modes_preserve_earlier_links_and_allow_more_of_same_pos(self):
        base, new, old = ('rapide', 'adjective'), ('rapidité', 'noun'), ('vitesse', 'noun')
        another, rate = ('ralentir', 'verb'), ('ralentissement', 'noun')
        prompt = ('prompt', 'adjective')
        self.create_pack([base, new, old, another, rate, prompt],
                         {base: [old], new: [prompt], old: [base], prompt: [new]})
        write_dump(self.fr, [french(base[0], 'adj', [new[0]]),
                             french(another[0], 'verb', [rate[0]])])
        manual, _ = self.run_stage('manual', english=False)
        spread, small = self.run_stage('coverage')
        rich, large = self.run_stage('rich', rich=True)
        self.assertEqual(manual['evidence'], [])
        self.assertIn(rate, small[another])
        self.assertNotIn(new, small[base])
        self.assertIn(new, large[base])
        self.assertIn(base, large[new])
        self.assertEqual(rich['evidence'][:len(spread['evidence'])], spread['evidence'])
        self.assertTrue(all(small[key] <= large[key] for key in small))
        _, repeat = self.run_stage('repeat', rich=True)
        self.assertEqual(large, repeat)

    def test_rejects_missing_ambiguous_and_inflected_evidence(self):
        base, noun, adjective = ('aimer', 'verb'), ('aimable', 'noun'), ('aimable', 'adjective')
        second, second_noun = ('parler', 'verb'), ('parlage', 'noun')
        third, third_noun = ('laver', 'verb'), ('lavage', 'noun')
        self.create_pack([base, noun, adjective, second, second_noun, third, third_noun])
        write_dump(self.fr, [french(base[0], 'verb', [noun[0]]),
                             french(second[0], 'verb'),
                             french(third[0], 'verb', [third_noun[0]], tags=['form-of'])])
        report, families = self.run_stage('rich', rich=True)
        self.assertFalse(any(families.values()))
        self.assertEqual(report['evidence'], [])

    def test_automatic_links_respect_exclusions(self):
        base, blocked = ('rapidité', 'noun'), ('décélérer', 'verb')
        self.create_pack([base, blocked])
        write_dump(self.fr, [french(base[0], 'noun', [blocked[0]])])
        write_dump(self.en, [{'lang_code': 'fr', 'word': blocked[0], 'pos': 'verb', 'senses': [{}],
                              'etymology_templates': [{'name': 'af', 'args': {
                                  '1': 'fr', '2': base[0], '3': '-er'}}]}])
        report, families = self.run_stage('rich', rich=True)
        self.assertEqual(report['evidence'], [])
        self.assertFalse(any(families.values()))

    def test_approved_two_hop_requires_reciprocal_path_and_preserves_citations(self):
        head, pivot, target = ('simplifier', 'verb'), ('simple', 'adjective'), ('simplement', 'adverb')
        self.create_pack([head, pivot, target], {head: [pivot], pivot: [head, target], target: [pivot]})
        write_dump(self.fr, [])
        manifest = self.root / 'approved.json'
        review = {'status': 'pending', 'pairs': [
            {'headword': head, 'via': pivot, 'relative': target,
             'sources': ['https://fr.wiktionary.org/wiki/simple', 'https://en.wiktionary.org/wiki/simplement']}
        ]}
        out = self.root / 'reviewed'
        write_json(manifest, review)
        with self.assertRaisesRegex(ValueError, 'requires release approval'):
            stage(self.pack, self.db, self.fr, out, self.supplements, approved_two_hop=manifest)
        self.assertFalse(out.exists())
        review['status'] = 'approved-for-next-release'
        write_json(manifest, review)
        report = stage(self.pack, self.db, self.fr, out, self.supplements, approved_two_hop=manifest)
        self.assertEqual(len(report['evidence']), 2)
        for link in report['evidence']:
            self.assertEqual(link['relation'], 'reviewed-two-hop')
            self.assertEqual(link['via'], pivot)
            self.assertEqual(link['second_source'], review['pairs'][0]['sources'][1])
        self.assertEqual({(tuple(link['from']), tuple(link['to'])) for link in report['evidence']},
                         {(head, target), (target, head)})
        review['pairs'][0]['via'] = ['inconnu', 'adjective']
        write_json(manifest, review)
        invalid = self.root / 'invalid'
        with self.assertRaisesRegex(ValueError, 'route no longer valid'):
            stage(self.pack, self.db, self.fr, invalid, self.supplements, approved_two_hop=manifest)
        self.assertFalse(invalid.exists())

    def test_explicit_supplements_and_held_member(self):
        base, member = ('rapide', 'adjective'), ('rapidité', 'noun')
        self.create_pack([base, member])
        write_json(self.supplements, {'source': 'fixture', 'families': [
            {'root': base, 'members': [member, ['inconnu', 'noun']]}]})
        write_dump(self.fr, [french(base[0], 'adj', [member[0]])])
        report, families = self.run_stage('manual', english=False)
        self.assertEqual(families, {base: {member}, member: {base}})
        self.assertEqual(len(report['held']), 1)

    def test_respects_per_pos_budget_in_both_directions(self):
        base, member = ('rapide', 'adjective'), ('rapidité', 'noun')
        existing = [(f'rapide{i}', 'adjective') for i in range(8)]
        self.create_pack([base, member, *existing], {member: existing})
        write_dump(self.fr, [french(base[0], 'adj', [member[0]])])
        _, families = self.run_stage('rich', rich=True)
        self.assertNotIn(member, families[base])
        self.assertEqual(families[member], set(existing))

    def test_does_not_replace_existing_output_or_stage_mismatched_inputs(self):
        self.create_pack([('rapide', 'adjective')])
        write_dump(self.fr, [])
        out = self.root / 'existing'
        out.mkdir()
        marker = out / 'marker'
        marker.write_text('keep')
        with self.assertRaisesRegex(ValueError, 'output already exists'):
            stage(self.pack, self.db, self.fr, out, self.supplements)
        self.assertEqual(marker.read_text(), 'keep')
        with closing(sqlite3.connect(self.db)) as db, db:
            db.execute('DELETE FROM entry')
        fresh = self.root / 'mismatch'
        with self.assertRaisesRegex(ValueError, 'headword coverage mismatch'):
            stage(self.pack, self.db, self.fr, fresh, self.supplements)
        self.assertFalse(fresh.exists())

    def test_rejects_rich_mode_without_second_dump(self):
        with self.assertRaisesRegex(ValueError, 'requires the English Wiktionary dump'):
            stage(self.pack, self.db, self.fr, self.root / 'rich', self.supplements, rich_families=True)

    def test_affix_templates_check_form_and_language(self):
        rows = []
        for word, args, tags, name in (
            ('rejouer', {'1': 'fr', '2': 're-', '3': 'jouer'}, [], 'prefix'),
            ('sur-jouer', {'1': 'fr', '2': 'sur-', '3': 'jouer'}, [], 'prefix'),
            ('déjouer', {'1': 'fr', '2': 'dé-', '3': 'jouer'}, [], 'surf'),
            ('jouais', {'1': 'fr', '2': 're-', '3': 'jouer'}, ['form-of'], 'prefix'),
            ('sousjouer', {'1': 'fr', '2': 'sous-', '3': 'jouer', 'lang1': 'en'}, [], 'prefix'),
        ):
            rows.append({'lang_code': 'fr', 'word': word, 'pos': 'verb', 'senses': [{'tags': tags}],
                         'etymology_templates': [{'name': name, 'args': args}]})
        write_dump(self.en, rows)
        evidence, exact = affix_evidence(self.en, {(row['word'], 'verb') for row in rows})
        self.assertEqual(exact, {('jouer', ('rejouer', 'verb')), ('jouer', ('sur-jouer', 'verb'))})
        self.assertIn(('jouer', 'déjouer'), evidence)
        self.assertNotIn(('jouer', 'jouais'), evidence)
        self.assertNotIn(('jouer', 'sousjouer'), evidence)


if __name__ == '__main__':
    unittest.main()

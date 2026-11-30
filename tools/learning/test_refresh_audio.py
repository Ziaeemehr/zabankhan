import contextlib
import hashlib
import io
import json
import pathlib
import tempfile
import unittest
from unittest.mock import patch
import refresh_audio


class RefreshAudioTest(unittest.TestCase):
    def test_immutable_files_hashes_and_verified_resume(self):
        with tempfile.TemporaryDirectory() as temp:
            root = pathlib.Path(temp)
            existing, output = root / 'old', root / 'new'
            existing.mkdir()
            original = b'old MP3 fixture'
            (existing / 'old.mp3').write_bytes(original)
            clip = dict(lesson='lesson1', turn='turn1', speaker='Lina', voice='Ana Florence',
                        file='old.mp3', bytes=len(original), sha256=hashlib.sha256(original).hexdigest())
            source = dict(level='A1', clips=[clip, dict(clip, lesson='lesson3')])
            (existing / 'manifest.json').write_text(json.dumps(source))
            pack = root / 'pack.json'
            pack.write_text(json.dumps(dict(lessons=[dict(id='empty', turns=[]),
                dict(id='lesson1', turns=[dict(id='turn1', speaker='Lina', french='Bonjour.')]),
                dict(id='empty2', turns=[]),
                dict(id='lesson3', turns=[dict(id='turn1', speaker='Lina', french='Bonjour.')])])))
            args = ['refresh_audio', str(pack), str(existing), str(output), '--language', 'fr']
            response = dict(audio_b64='bmV3IG1wMw==', sentences=[dict(offset_ms=0, duration_ms=1000)])
            with patch('sys.argv', args), patch('refresh_audio.post', return_value=response) as synth, contextlib.redirect_stdout(io.StringIO()):
                refresh_audio.main()
                refresh_audio.main()
                self.assertEqual(synth.call_count, 2)
                self.assertEqual(synth.call_args.args[1]['speaker'], 'Sofia Hellen')
                manifest = json.loads((output / 'manifest.json').read_text())
                self.assertEqual([c['lesson'] for c in manifest['clips']], ['lesson1', 'lesson3'])
                result = manifest['clips'][0]
                self.assertNotEqual(result['file'], 'old.mp3')
                self.assertEqual(result['sha256'], hashlib.sha256(b'new mp3').hexdigest())
                # A corrupted staged clip must be regenerated rather than silently resumed.
                (output / result['file']).write_bytes(b'bad')
                refresh_audio.main()
                self.assertEqual(synth.call_count, 3)
            self.assertEqual((existing / 'old.mp3').read_bytes(), original)
            self.assertEqual(json.loads((existing / 'manifest.json').read_text()), source)

    def test_missing_turns_require_explicit_complete_release(self):
        with tempfile.TemporaryDirectory() as temp:
            root = pathlib.Path(temp)
            existing, output = root / 'old', root / 'new'
            existing.mkdir()
            (existing / 'manifest.json').write_text(json.dumps(dict(level='A1', clips=[])))
            pack = root / 'pack.json'
            pack.write_text(json.dumps(dict(lessons=[dict(id='newlesson', unitId='unit9', turns=[
                dict(id='turn1', speaker='Sara', french='Bonjour.')])])))
            args = ['refresh_audio', str(pack), str(existing), str(output), '--language', 'fr']
            response = dict(audio_b64='bmV3IG1wMw==', sentences=[dict(offset_ms=0, duration_ms=1000)])
            with patch('sys.argv', args), patch('refresh_audio.post', return_value=response) as synth, contextlib.redirect_stdout(io.StringIO()):
                refresh_audio.main()
                synth.assert_not_called()
                args.append('--include-missing')
                refresh_audio.main()
                refresh_audio.main()
                self.assertEqual(synth.call_count, 1)
            result = json.loads((output / 'manifest.json').read_text())['clips']
            self.assertEqual(len(result), 1)
            self.assertEqual((result[0]['lesson'], result[0]['turn'], result[0]['unit']), ('newlesson', 'turn1', 'unit9'))
            self.assertEqual(result[0]['voice'], 'Ana Florence')
            self.assertTrue((output / result[0]['file']).is_file())
            self.assertEqual(json.loads((existing / 'manifest.json').read_text())['clips'], [])


if __name__ == '__main__':
    unittest.main()

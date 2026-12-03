import base64
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from synth_audio import synthesize, voice_for, FEMALE_VOICES, MALE_VOICES


class VoiceAssignmentTest(unittest.TestCase):
    def test_rotation_and_continuity(self):
        for index in range(8):
            assigned = {}
            self.assertEqual(voice_for('Lina', assigned, index), FEMALE_VOICES[index % 2])
            self.assertEqual(voice_for('Paul', assigned, index), MALE_VOICES[index % 2])
            self.assertEqual(voice_for('Lina', assigned, index), assigned['Lina'])
            self.assertNotEqual(voice_for('Maya', assigned, index), assigned['Lina'])
            self.assertNotEqual(voice_for('Hugo', assigned, index), assigned['Paul'])

    def test_unknown_and_exhausted_cast_fail(self):
        with self.assertRaises(SystemExit):
            voice_for('Uncast role', {})
        assigned = {}
        for name in ('Lina', 'Maya'):
            voice_for(name, assigned)
        with self.assertRaises(SystemExit):
            voice_for('Nora', assigned)

    def test_new_roles_are_explicitly_cast(self):
        for name in ('Lila', 'Nadia', 'Samira', 'Accueil', 'Affiche', 'Agent', 'Samir', 'Romain', 'Émile'):
            self.assertTrue(voice_for(name, {}))


class VersionedAudioTest(unittest.TestCase):
    def test_resumes_verified_audio_and_resynthesizes_changed_text(self):
        bundle = {"lessons": [{
            "id": "test.lesson", "unitId": "test.unit", "level": "B1", "targetLanguage": "fr",
            "turns": [{"id": "t1", "speaker": "Lina", "french": "Première phrase."}],
        }]}
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            with patch("synth_audio.post") as request:
                request.return_value = {
                    "audio_b64": base64.b64encode(b"clip one").decode(),
                    "sentences": [{"offset_ms": 0, "duration_ms": 1000}],
                }
                synthesize(bundle, output, "http://localhost", 0, level="B1", varied=True)
                manifest = json.loads((output / "manifest.json").read_text())
                original = manifest["clips"][0]
                self.assertEqual(manifest["level"], "B1")
                self.assertEqual(original["sha256"], hashlib.sha256(b"clip one").hexdigest())
                self.assertEqual(original["unit"], "test.unit")
                synthesize(bundle, output, "http://localhost", 0, level="B1", varied=True)
                self.assertEqual(request.call_count, 1)
                bundle["lessons"][0]["turns"][0]["french"] = "La phrase a changé."
                request.return_value["audio_b64"] = base64.b64encode(b"clip two").decode()
                synthesize(bundle, output, "http://localhost", 0, level="B1", varied=True)
                updated = json.loads((output / "manifest.json").read_text())["clips"][0]
                self.assertEqual(request.call_count, 2)
                self.assertNotEqual(updated["file"], original["file"])
                self.assertEqual((output / original["file"]).read_bytes(), b"clip one")
                (output / updated["file"]).write_bytes(b"damaged")
                synthesize(bundle, output, "http://localhost", 0, level="B1", varied=True)
                self.assertEqual(request.call_count, 3)
                self.assertEqual((output / updated["file"]).read_bytes(), b"clip two")


if __name__ == '__main__':
    unittest.main()

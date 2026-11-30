import unittest
from synth_audio import voice_for, FEMALE_VOICES, MALE_VOICES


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


if __name__ == '__main__':
    unittest.main()

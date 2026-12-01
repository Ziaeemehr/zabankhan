# Experimental offline French TTS licensing

The app is licensed under MIT.

The experimental French voice model is Piper `fr_FR-tom-medium`, licensed under AGPLv3. The feature also uses espeak-ng, licensed under GPLv3. For that reason this feature stays behind the `isDebugBuild` gate and MUST NOT ship in a store release unless the owner decides otherwise.

The model is not bundled in the APK. It is downloaded from the sherpa-onnx releases. The pinned sherpa-onnx 1.13.8 AAR SHA-256 is `4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50`. The model SHA-256 is `3d8258ef8466b5d5f2cc46c06e1415d3d01c9cbaeed8b6d5b3d152073672472c`; size is 67,202,955 bytes (about 64.1 MiB).

Links:

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — Apache-2.0
- [Piper](https://github.com/rhasspy/piper) — AGPLv3
- [espeak-ng](https://github.com/espeak-ng/espeak-ng) — GPLv3

The owner decides whether this feature may be distributed.

# Learning pack manifest schema (draft)

`pack-manifest.schema.json` describes the draft manifest for a versioned learning pack. It covers the pack identity and compatibility (`packId`, `version`, `schemaVersion`, `minAppVersion`), dependencies, HTTPS archive location, archive hash and sizes, supported instructional locales, rights metadata, and the archive's individual files with expanded sizes and SHA-256 hashes.

## Size limits

- Archive: at most 50 MiB compressed.
- Installed pack: at most 200 MiB expanded.
- Individual expanded file: at most 50 MiB.
- File list: 1–512 entries.

These are provisional hard ceilings for validation, not recommended pack targets. Section 8's initial targets remain under 1 MB compressed for the starter fixture and under 2 MB for text-only unit packs where practical; audio should be separate. Measure real packs before revising limits.

`sha256` values are lowercase, 64-character hexadecimal SHA-256 digests. The top-level digest identifies the downloaded archive; each file digest supports verification after extraction. A validator must also enforce that declared sizes agree with actual data, file paths are unique and safe, and file sizes sum within `installedBytes`; JSON Schema alone cannot express those cross-field checks. Only HTTPS URLs should be accepted, and the trusted origin/catalog must be pinned by the application.

This is a draft contract. Increment `schemaVersion` when an incompatible manifest change is introduced and update the supported version in the application contract.

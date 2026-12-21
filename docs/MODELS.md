# Bundled Models

F.R.I.D.A.Y bundles LiteRT-LM model files in the APK for offline local inference. The `.litertlm` files are large and are excluded from git (`.gitignore` excludes `app/src/main/assets/models/*.litertlm`), so a clean clone does not contain them.

## Files

| File | Size (bytes) | SHA-256 | Source |
| --- | --- | --- | --- |
| `Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm` | 343490560 | `bf1aba9ce8d963124407353c6aa4cbcbf72eba78db21ae133de983eac672ce83e0` | Hugging Face `litert-community/Qwen3-0.6B` |
| `granite-4.0-h-350m_int8.litertlm` | 436060160 | `16fa5cce692b4b6b3809016826df9c7d336ab9943913ee32444a9a9974ea072d` | Hugging Face `litert-community/granite-4.0-h-350m` |
| `granite-4.0-h-350m_fp16.litertlm` | 723271680 | `2794499e576fd9131c701e62dcb224ddd93c73aac8172161a4d1a90869687b4b` | Hugging Face `litert-community/granite-4.0-h-350m` |

Hashes above are for the files bundled in v0.12.2 local builds. If you download replacements from upstream, verify against the upstream repository files and update this table if the bundled files change.

CI runners and the published release asset do not bundle `.litertlm` files (they are gitignored). A clean-checkout/CI APK has no bundled models and local inference is unavailable until you place a `.litertlm` file and load it by path; see the README download note for the model-less release APK.

License terms for the weights are those on the upstream model cards. See [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).

## Placement

Place the three files, with exactly these filenames, in:

```
app/src/main/assets/models/
```

The build marks `litertlm` assets as uncompressed (`noCompress`), so they are stored uncompressed inside the APK and copied to `files/models/` in app storage on first launch. Allow roughly 1.5 GB of device storage for the copied models in addition to the installed APK.

## Clean checkout

1. Clone the repository.
2. Download the three `.litertlm` files from the Hugging Face repositories in the table above.
3. Verify each file against the SHA-256 in the table:
   - Linux/macOS: `sha256sum app/src/main/assets/models/*.litertlm`
   - Windows (PowerShell): `Get-FileHash app/src/main/assets/models/*.litertlm -Algorithm SHA256`
4. Place the files in `app/src/main/assets/models/`.
5. Build as described in the README (`assembleDebug` or `assembleRelease`).

Gradle compiles and packages an APK without the model files, so a build can succeed on a clean checkout with no models present. That APK has nothing to copy on first launch, so its model manager shows no bundled models and local inference is unavailable until you place a `.litertlm` file and load it by path. Release APKs published for download are built with the model files present.

## CI note

CI workflows check out git sources only, so the `.litertlm` files (gitignored) are absent on CI runners. APKs produced as CI artifacts therefore do not bundle models. Use a local build with the files in place for a distributable release APK. See [RELEASING.md](RELEASING.md).

# Third Party Notices

F.R.I.D.A.Y source code in this repository is licensed under the Apache License, Version 2.0 (see [LICENSE](LICENSE)). This file lists the main third party libraries and bundled models used by the app, from `app/build.gradle.kts`.

Where a license is not stated with certainty, this file points to the upstream license instead of summarizing terms.

## Libraries

| Library | Version in this repo | Used for | License |
| --- | --- | --- | --- |
| AndroidX Core (`androidx.core:core-ktx`) | 1.15.0 | Core AndroidX utilities | Apache License 2.0 (AndroidX, see upstream) |
| AndroidX Splashscreen (`androidx.core:core-splashscreen`) | 1.0.1 | Splash screen | Apache License 2.0 (see upstream) |
| AndroidX Lifecycle (`lifecycle-runtime-ktx`, `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`) | 2.8.7 | Lifecycle and ViewModel integration | Apache License 2.0 (see upstream) |
| AndroidX Activity Compose (`androidx.activity:activity-compose`) | 1.9.3 | Compose activity integration | Apache License 2.0 (see upstream) |
| Jetpack Compose (`androidx.compose.*` via Compose BOM 2024.10.01: ui, ui-graphics, ui-tooling-preview, material3, material-icons-extended) | BOM 2024.10.01 | UI toolkit and Material 3 components | Apache License 2.0 (see upstream) |
| Kotlin Coroutines (`org.jetbrains.kotlinx:kotlinx-coroutines-android`, pinned to 1.7.3) | 1.7.3 | Asynchronous work and streaming | Apache License 2.0 (see upstream) |
| LiteRT-LM (`com.google.ai.edge.litertlm:litertlm-android`, Google AI Edge) | 0.16.1 | On-device LLM inference runtime | Apache License 2.0 (see upstream) |
| Multiplatform Markdown Renderer (`com.mikepenz:multiplatform-markdown-renderer-m3`) | 0.27.0 | Markdown rendering in chat | Apache License 2.0 (see upstream) |

Test and debug only dependencies (not shipped in the release APK runtime): JUnit 4.13.2, kotlinx-coroutines-test 1.7.3, org.json 20240303, `androidx.compose.ui:ui-tooling`, and `androidx.compose.ui:ui-test-manifest`. Their licenses apply upstream (see each project repository).

The Gradle build excludes bundled `META-INF/{AL2.0,LGPL2.1}` notice files from packaged resources. Upstream license texts remain available from the respective projects.

## Bundled models

The release APK bundles converted model files under `app/src/main/assets/models/` (excluded from git, see [docs/MODELS.md](docs/MODELS.md)):

| File | Upstream source |
| --- | --- |
| `Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm` | `litert-community/Qwen3-0.6B` on Hugging Face (Qwen3-0.6B, dynamic 4-bit quantization) |
| `granite-4.0-h-350m_int8.litertlm` | `litert-community/granite-4.0-h-350m` on Hugging Face (Granite 4.0 350M, int8) |
| `granite-4.0-h-350m_fp16.litertlm` | `litert-community/granite-4.0-h-350m` on Hugging Face (Granite 4.0 350M, fp16) |

Model weights are subject to the license stated on the upstream Hugging Face model card for each repository. See the upstream license for the applicable terms. The Apache License 2.0 for this repository covers the F.R.I.D.A.Y source code and does not relicense bundled model weights.

## Android platform

The app uses Android platform APIs (including speech recognition and text-to-speech intents) provided by the device. Those services are governed by the device vendor and engine provider terms, not by this project.

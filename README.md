# Elegant Player

Modern, elegant native **Kotlin** media player with iPhone-inspired UI.

## Features

- **Jetpack Compose + Material 3** – clean, minimal iOS-style interface (dark/light)
- **Media3 / ExoPlayer** – solid codec support (MP3, AAC, FLAC, Opus, WAV, OGG, DASH, HLS, SmoothStreaming, etc.) via Android MediaCodec
- **Playback volume control** – adjusts ExoPlayer output directly
- **Device-supported Equalizer bands** with touch-friendly custom sliders, presets, Bass Boost, and Virtualizer
- **Persistent music library** – choose one or more folders, index audio into a local library, and play by folder
- **Saved playback settings** – volume and equalizer settings are restored on the next launch
- **Foreground media service** with MediaSession (lockscreen / notification controls, Bluetooth, etc.)
- **ABI optimization** – only `armeabi-v7a` + `arm64-v8a` (no x86 bloat). Universal APK + per-ABI splits produced
- **R8 full mode + resource shrinking** for smaller release builds
- **GitHub Actions** workflow that builds signed APK/AAB and uploads artifacts

## Requirements

- Android Studio Ladybug / Koala or newer (AGP 8.7+, Kotlin 2.0+)
- JDK 17
- minSdk 26 (Android 8.0)

## Quick start

```bash
git clone <your-repo>
cd ElegantPlayer
./gradlew assembleDebug
```

Install:

```bash
./gradlew installDebug
```

## Signing (local)

1. Create a keystore:
   ```bash
   keytool -genkey -v -keystore release.keystore -alias elegant -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Create `keystore.properties` in project root:
   ```properties
   storeFile=release.keystore
   storePassword=your-store-password
   keyAlias=elegant
   keyPassword=your-key-password
   ```
3. `./gradlew assembleRelease`

## GitHub Actions – signed artifacts

1. Generate base64 of keystore:
   ```bash
   base64 -w0 release.keystore > keystore.b64
   ```
2. In repo **Settings → Secrets and variables → Actions** add:
   - `KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`
3. Push to `main` / `master` or create a tag `v*`.  
   Workflow will produce:
   - Debug APK
   - Release APKs (universal + `armeabi-v7a` + `arm64-v8a` splits)
   - Release AAB  
   Artifacts appear under the Actions run. On tags a GitHub Release is created automatically.

## Project structure

```
ElegantPlayer/
├── app/
│   ├── src/main/java/com/elegantplayer/app/
│   │   ├── MainActivity.kt
│   │   ├── ElegantPlayerApp.kt
│   │   ├── library/        # SAF folder scanner and local music database
│   │   ├── player/          # ExoPlayer service, EQ, ViewModel
│   │   └── ui/              # Compose screens, theme, components
│   └── build.gradle.kts     # ABI filters, signing, Media3 deps
├── .github/workflows/build-signed.yml
└── README.md
```

## Notes on codecs & size

- Default Media3 uses device **MediaCodec** (hardware when available). Covers the vast majority of real-world files.
- Optional FFmpeg extension is commented out in `app/build.gradle.kts` because it significantly increases APK size. Uncomment only if you need rare codecs.
- `ndk.abiFilters` + `splits.abi` keep the download size reasonable for ARMv7 and ARM64 devices.

## License

MIT – free to use and modify.

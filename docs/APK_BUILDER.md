# APK Builder workflow

## Debug build

1. Install JDK 17, Android SDK Platform 36, NDK `29.0.13113456`, CMake `3.31.6` and Gradle `8.14.3`.
2. Run `./scripts/fetch-llama-cpp.sh` to fetch the pinned upstream Android runtime and apply the small, version-controlled tuning patch.
3. Run `gradle --no-daemon :app:assembleDebug` or open the project in Android Studio after step 2.
4. Debug artifact: `app/build/outputs/apk/debug/app-debug.apk`.
5. GitHub Actions runs the same build for `arm64-v8a` on pushes to `main` and uploads the APK artifact.

## Package size

- Only `arm64-v8a` is packaged in this target build.
- GGUF and mmproj files are not embedded in the APK.
- Release builds enable R8 and resource shrinking; release signing is not configured.

## Runtime acceptance

A successful Gradle build proves only that the APK compiles. The model must still be loaded and tested on a physical ARM64 device. Record model load time, memory, prefill speed, decode speed, thermal behavior, cancellation and unload results before calling a device profile validated.

## Release signing

A release APK must be signed with the owner's private signing key in a secure CI secret or local keystore. Never commit keystore files or passwords. The workflow currently creates a debug APK only.

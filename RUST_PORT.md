# RustOS 0.9 — staged Rust migration

## What is now implemented in Rust
The `rust-core` cdylib owns the following deterministic launcher-domain logic:
- horizontal/vertical gesture classification;
- pager fling target selection and page clamping;
- app category mapping from Android ApplicationInfo category/flags;
- grid page count (used by desktop page construction) and item-to-page calculations (available through JNI);
- bounded adjacent-item movement used by the existing ordered-list preference operation.

The Kotlin `RustCore` object is the JNI boundary and keeps safe Kotlin fallbacks when the native library is unavailable. `AppRepository`, `Prefs`, and `Pager` now call the Rust-backed domain methods.

## Still Android/Kotlin
Android lifecycle, Activities/Views, package discovery, Drawable/icon loading, SharedPreferences storage, permissions, launching activities, and system navigation integration remain Kotlin because they use Android framework APIs. The UI/design files have not been redesigned.

## Build
Requires JDK 17, Android SDK/NDK, Rust stable, and `cargo-ndk`.
The Gradle `preBuild` task compiles Rust for `armeabi-v7a`, `arm64-v8a`, and `x86_64` into `app/src/main/jniLibs`.
CI installs these prerequisites and runs `gradle assembleDebug`.

## Verification status
Source-level changes are included. An Android APK has not been built or tested on a device in this environment. Run `cargo test --manifest-path rust-core/Cargo.toml` and `gradle assembleDebug` with the prerequisites above before installing.

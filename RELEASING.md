# Building and releasing

How to build the signed APK and cut a release. The signing key is a secret and is not in this repo.

## Prerequisites

- JDK 17 (Android Studio ships one at its `jbr`).
- Android SDK with platform `android-35` and build-tools `35.0.0`. Point `ANDROID_HOME` at it, or add `sdk.dir=/path/to/sdk` to `local.properties`.

## Signing key

The release is signed with its own key, kept out of git (`keystore/` and `keystore.properties` are gitignored). To build a release you need both files back in place:

- Put `keka-release.jks` in `keystore/` at the repo root.
- Put `keystore.properties` at the repo root:

```
storeFile=keystore/keka-release.jks
storePassword=<password>
keyAlias=keka
keyPassword=<password>
```

Get these from your private backup. Without them, `assembleRelease` falls back to an unsigned build.

Keep the key. Updates only install over an existing install if signed with the same key. Lose it and the next version needs a new key and a one time uninstall.

## Build

```
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

## Release to GitHub

The app lives on the personal account `shaimak`. If you use more than one `gh` account, switch before pushing and switch back after.

```
gh auth switch -u shaimak
git push origin main
cp app/build/outputs/apk/release/app-release.apk KekaAutoClock-vX.Y.apk
gh release create vX.Y KekaAutoClock-vX.Y.apk --repo shaimak/KekaAutoClock --title "vX.Y" --notes "..."
```

To replace the APK on an existing release, use `gh release upload vX.Y file --clobber`.

Bump `versionCode` and `versionName` in `app/build.gradle.kts` for each release.

## Package

`com.halfmoonlabs.kekaautoclock`.

# Build KaiTerm for Android

The build uses the [shared library](https://github.com/kaiterm-dev/app-shared-library), which must be checked out next to this repository:

```sh
git clone https://github.com/kaiterm-dev/app-android.git
git clone https://github.com/kaiterm-dev/app-shared-library.git shared-library
cd app-android
```

To use a checkout in another place, pass `-Pkaiterm.shared.path=<path>` to Gradle.

## Requirements

- A full JDK, such as the one in Android Studio. Point `JAVA_HOME` at it.
- The Android SDK with the NDK and CMake. Point `ANDROID_HOME` at it, or open the project in Android Studio.

Build libssh2 and OpenSSL once before the first build, as described in the Android section of the shared library's [BUILD.md](https://github.com/kaiterm-dev/app-shared-library/blob/master/BUILD.md#android).

## Run

Open the project in Android Studio and run the `KaiTerm` configuration, or install a debug build on a connected device or running emulator:

```sh
./gradlew :KaiTerm:installDebug
```

## Package

```sh
./gradlew :KaiTerm:assembleDebug
./gradlew :KaiTerm:assembleRelease -PappVersion=1.2.3
```

The APKs are in `KaiTerm/build/outputs/apk`. The release APK is unsigned. Sign it with your own key before you install it:

```sh
apksigner sign --ks <your.keystore> --out KaiTerm.apk KaiTerm/build/outputs/apk/release/KaiTerm-release-unsigned.apk
```

An APK signed with another key cannot update an installed official release. Uninstall that one first.

## Test

```sh
./gradlew :KaiTerm:testDebugUnitTest
```

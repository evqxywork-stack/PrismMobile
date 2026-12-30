# Building Prism Mobile

## Requirements

- JDK 17 for Gradle, JDK 8 for the GLFW toolchain
- Android SDK platform 34, Build Tools 34.0.0, NDK 25.2.9519653
- Gradle Wrapper 8.11.1 (included), Git, and an internet connection for public dependencies
- Set `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) to your SDK. Gradle must be able to locate both JDKs.

On Linux/macOS, clone this repository. Install the Android components with Android Studio or sdkmanager.

## Build with a local development signing key

The repository deliberately excludes signing keys. Generate a new debug key with the standard Android development credentials:

```sh
keytool -genkeypair -v -keystore "$HOME/prism-mobile-dev.keystore" \
  -storepass android -alias androiddebugkey -keypass android \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Prism Mobile Development"
export PRISM_MOBILE_DEBUG_KEYSTORE="$HOME/prism-mobile-dev.keystore"
chmod +x gradlew
./gradlew --no-daemon jre_lwjgl3glfw:build
./gradlew --no-daemon -Pkotlin.compiler.execution.strategy=in-process \
  ZalithLauncher:assembleDebug -Darch=arm64 -Dprism.onDemandRuntimes=true
```

The packaged release configuration produces a standalone ARM64 APK with Java 8/21 and renderers; Java 17/25 are available on demand. The runtime flag keeps the same supported Java and graphics features; Java 17/25 are installed on demand. The old environment variable and Gradle flag remain accepted as compatibility aliases. The output is under `ZalithLauncher/build/outputs/apk/debug/`.

Do not distribute your keystore or use it for production signing. This locally signed build has a different signature from the distributed beta release. Android will not install it as an update to an APK with a different signature.

## Tests

```sh
mkdir -p ../visual-qa
./gradlew --no-daemon -Pkotlin.compiler.execution.strategy=in-process \
  ZalithLauncher:testDebugUnitTest ZalithLauncher:lintVitalDebug \
  -Darch=arm64 -Dprism.onDemandRuntimes=true
```

Tests render Android widgets using Robolectric. The historical visual reference can be supplied manually as `../82456.png`; in a clean public checkout the home test generates a synthetic fixture instead. Use real Android hardware to validate game rendering, input, video capture, and other device-dependent behavior.

To verify the ARM64 package contents:

```sh
python3 tools/verify-full-apk.py <path-to-apk>
```

The GitHub Actions workflow builds and tests a **development-signed** APK; release APKs require a separate private signing procedure.

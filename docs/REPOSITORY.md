# Repository layout and compatibility

- `ZalithLauncher/` contains the Android application (Java, Kotlin, layouts, native bridges and embedded runtime assets).
  - `src/main/java/com/movtery/zalithlauncher/ui/prism/`: Prism Mobile UI.
  - `src/main/java/com/movtery/zalithlauncher/feature/`: launcher features and services.
  - `src/main/jni/` and `src/main/jniLibs/`: native bridge code and bundled native libraries.
  - `src/main/assets/components/`: runtime components; some are installed on demand.
  - `src/test/`: unit tests and Robolectric visual verification.
- `jre_lwjgl3glfw/`: GLFW Java compatibility source, builds the launcher component JAR.
- `tools/`: reproducible packaging, branding and native bridge tests.
- `docs/`: build-independent documentation, branding, provenance and archived concepts.
- `third_party/`: third-party acknowledgements, licenses and notices.

The prebuilt native libraries and runtime archives are functional build inputs, not generated clutter.
Build outputs, local IDE files, generated compatibility JARs and private signing files are ignored.

## Why some old names still exist

The public identity and APK filenames now use **Prism Mobile**. Some internal names from DotCraft and upstream Zalith/Pojav must remain unchanged:

- Android's existing `org.dotcraft.launcher.zalith.debug` application ID (and base ID), storage-provider authority, namespace, native/JNI classes and signing identity. Changing them would install a different app or break runtime linking.
- Existing instance metadata directories such as `DotCraft/`, private config/preferences keys, keystore aliases, portable backup schema identifiers, recording filenames and storage folders, and the touch controller socket. Renaming them without migration would hide or invalidate existing data.
- Existing renderer identifiers and native environment contracts, e.g. `dotcraft-native-vulkan` and `DOTCRAFT_MODERN_BACKEND`, plus Android resource IDs. These are compatibility interfaces, not the visible product name.
- Historical documentation and upstream attributions preserve their original names.

New source code, UI packages, resource **files**, documentation and generated APK filenames should use Prism Mobile naming where doing so does not change those interfaces. Developer builds accept the new `PRISM_MOBILE_DEBUG_KEYSTORE` environment variable and `-Dprism.onDemandRuntimes=true`, and the former equivalents still work.

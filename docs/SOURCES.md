# Source provenance

The independently designed [Split identity](branding/README.md) is shipped as Prism Mobile artwork from 0.10.15 onward.

Prism Mobile 0.10.14 Beta (formerly DotCraft) derives from the exact [Zalith Launcher 1 source revision ed8a5c873b25f19d08aef5bdfc1084fd9aff836c](https://github.com/ZalithLauncher/ZalithLauncher/tree/ed8a5c873b25f19d08aef5bdfc1084fd9aff836c), GNU GPL v3.

The public repository starts with a clean snapshot of that revision plus Prism Mobile's changes. Original upstream commit history remains available in the linked repository. The public snapshot deliberately excludes inherited keystore files and all private beta signing material; no upstream history containing those files is copied to this repository. Historical upstream acknowledgements are preserved in [original README](upstream/README.en.md).

The Android app code is in `ZalithLauncher/`, the GLFW compatibility JAR source is in `jre_lwjgl3glfw/`. Native bridge source and build files are in `ZalithLauncher/src/main/jni/`. Build requirements and scripts are documented in [BUILDING.md](../BUILDING.md).

## Additional source and license references

- [Prism Launcher 9.4](https://github.com/PrismLauncher/PrismLauncher/tree/9.4), selected interface icon assets and logo; see [asset notice and copying information](../third_party/prism94-icons/NOTICE.md).
- [Pojav-Glow-Worm SDL3 bridge, pinned commit](https://github.com/Vera-Firefly/Pojav-Glow-Worm/tree/cca3d3f8c7153a6b622072da22ecdef018ad878d), GPL-3.0, adapted in native source; see [notice](../third_party/glow-sdl/NOTICE.md).
- [FlameLauncher-SDL3 releases](https://github.com/FlameLaunchers/FlameLauncher-SDL3/releases/tag/lwjgl-v3.4.3-1) and [FlameLauncher-Android pinned revision](https://github.com/FlameLaunchers/FlameLauncher-Android/tree/a7aa49341eddefac612d33c412caf00952cc8cb0), referenced by the runtime download manifests. Downloaded dependencies have integrity checks; no Minecraft client JAR is bundled.
- [LWJGL](https://github.com/LWJGL/lwjgl3), [SDL](https://github.com/libsdl-org/SDL), [Mesa](https://gitlab.freedesktop.org/mesa/mesa), [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher) and [OpenJDK](https://github.com/openjdk). Inherited prebuilt runtime/native components are preserved from the pinned Zalith source. Refer to upstream acknowledgements and included licenses for individual component terms.
- Noto Sans, SIL Open Font License, included [license](../ZalithLauncher/src/main/assets/dotcraft-fonts/LICENSE.txt).
- Additional references and implementation notes are in the [detailed changelog](CHANGELOG-DETAILS.md).

The packaged application includes notices. No private data, signing credentials or game files are required to build the public source.

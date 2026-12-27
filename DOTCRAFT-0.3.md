# DotCraft 0.3.0 beta — Zalith 1 edition

This version uses **Zalith Launcher 1** as its complete technical starting point, not the Amethyst fork from DotCraft 0.1/0.2. Exact upstream revision: `ed8a5c873b25f19d08aef5bdfc1084fd9aff836c` (ZalithLauncher/ZalithLauncher). The project is distributed under GPL-3.0, with upstream license, credits and component licenses preserved. Zalith itself derives from PojavLauncher and Boardwalk. PrismLauncher 9.4's desktop screenshots were used as the visual reference; DotCraft's interface is separately implemented and does not use Prism's logo or assets.

## New UI

- Compact desktop-style dark window, centered titlebar, toolbar, grouped live version tiles, filter field, and selected-instance action column. Group assignment uses Zalith's persistent favorites structure. Actual `VersionsManager` state drives the view and launch events.
- Custom version browser, modloader setup layout, account manager, settings sidebar, instance inspector, file and mod management panels, and download category navigation. The underlying Zalith native launch/JVM/renderers, Microsoft authentication, downloads, game installation, mod/catalog tools, touch controls and specialized utility dialogs remain in use. Some specialist content result lists and dialogs retain upstream UI components; they are not yet all independently rewritten.
- Persistent settings controls use Zalith's actual `AllSettings` and `VersionConfig`. These include RAM, Java runtime/import, render scale, compatible renderer/driver, VSync, controls, gyro, FPS/memory overlays, downloads, version isolation and per-instance settings.
- Own package `org.dotcraft.launcher.zalith.debug` keeps the incompatible old Amethyst-based beta installed separately. Independent app icon, window label and private storage paths; old Android external root `games/DotCraftZ`. Automatic upstream Zalith update/notice checks are disabled so DotCraft won't silently offer an upstream APK.
- Runtime importer checks destination paths and constructs runtime-relative symlinks safely; original GPL/OpenJDK licenses remain in the archives.

## Build and installation

JDK 17 for Gradle, JDK 8 toolchain for GLFW components, Gradle 8.11.1, Android SDK 34 and build tools 34.0.0, NDK 25.2.9519653. Clone the exact upstream revision and apply the source patch. Run `./gradlew jre_lwjgl3glfw:build` and then `./gradlew ZalithLauncher:assembleDebug -Darch=arm64 -Ddotcraft.compact=true` for a slim APK. Set `-Ddotcraft.compact=false` to include all four upstream Java runtimes (8, 17, 21, 25). The debug build can use a separate debug signing key via `DOTCRAFT_DEBUG_KEYSTORE`. Never distribute a private signing key. Use a licensed Minecraft Java Edition account for full game access. No CurseForge API key was supplied; CurseForge API features are disabled in this build. The game itself is not included.

The Drive-compatible ARM64 build has Java 8 and 21 built in. Java 17 and 25 can be imported with **Settings → Java → Import Java runtime (.tar.xz)** using the accompanying archives, built by combining the upstream distribution's universal and ARM64 tarballs. No extraction on the phone is needed before importing. A full single APK can also be built with the same package and signature.

The compilation, APK signature, manifest and ZIP integrity have been verified. This is a debug-signed test build; device installation, Microsoft login and game rendering are not yet verified on a real phone. Android 8 (API 26) or higher, ARM64 only for the distributed variants. Previous 0.2 remains installable separately.

Upstream: https://github.com/ZalithLauncher/ZalithLauncher . Runtime builds: https://github.com/ZalithLauncher/Android-OpenJDK-Build . Prism visual reference: https://prismlauncher.org/ . DotCraft is unofficial and affiliated with neither Prism nor Zalith nor Mojang/Microsoft.

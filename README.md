<div align="center">
  <img src="docs/branding/split-repository.png" width="104" alt="Prism Mobile icon">
  <h1>Prism Mobile</h1>
  <p>An unofficial open-source Minecraft: Java Edition launcher for Android.</p>
  <p>
    <a href="https://github.com/evqxywork-stack/PrismMobile/releases"><img alt="GitHub release" src="https://img.shields.io/github/v/release/evqxywork-stack/PrismMobile?include_prereleases&label=release"></a>
    <a href="LICENSE"><img alt="GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue"></a>
    <img alt="Android 8+" src="https://img.shields.io/badge/Android-8%2B-3DDC84">
    <img alt="ARM64" src="https://img.shields.io/badge/architecture-ARM64-64748b">
  </p>
  <p><a href="https://github.com/evqxywork-stack/PrismMobile/releases">Download APK</a> · <a href="#build-from-source">Build from source</a> · <a href="https://github.com/evqxywork-stack/PrismMobile/issues">Report an issue</a></p>
</div>

Prism Mobile is based on [Zalith Launcher 1](https://github.com/ZalithLauncher/ZalithLauncher) and the PojavLauncher ecosystem. It brings a classic desktop-inspired instance manager and interface to Android, with tools tailored to playing Minecraft Java on mobile devices.

## Features

| | |
| --- | --- |
| **Classic interface** | Desktop-inspired panels, adaptive UI scale, instance search, groups and favorites. |
| **Instance management** | Separate instances, mod loaders, Modrinth modpack import, mod/resource/shader management and backups. |
| **Graphics and performance** | Custom resolution and stretch mode, rendering profiles, runtime and GPU driver selection, FPS/RAM monitoring and an optional adaptive GL resolution mode. |
| **Gameplay capture** | Game-only recording with internal audio on compatible Android devices, selectable codec and bitrate, up to 120 FPS where supported, and short instant replays. |
| **Skin Studio** | Rotatable 3D preview, 2D and direct 3D pixel painting, classic/slim models, layers, brush/eraser/fill/picker, undo and local PNG library/import/export. |
| **Touch and controller** | Editable touch layouts, radial quick actions, physical gamepad mappings and adjustable floating menu button. |
| **Diagnostics and recovery** | Local log analysis, compatibility guidance, file-integrity checks, 60-second FPS benchmark and reversible performance suggestions. |

## Interface

Classic is the only active interface. Wide windows have a desktop menu bar, a draggable instance-action pane, and familiar keyboard shortcuts and mouse context actions. Touch uses the existing controls. The menu bar and pane width can be adjusted under **View**. Adjust scale, layout density and the app icon in **Settings → Launcher → Interface**. The former Nova and Prism Next concepts are archived in the source history.

## Download and install

1. Open [Releases](https://github.com/evqxywork-stack/PrismMobile/releases) and download the latest ARM64 APK.
2. Install on an Android 8.0+ ARM64 device. Android may ask for permission to install from the selected source.
3. Add an instance and choose a Minecraft version. Sign in with an account that owns Minecraft: Java Edition.

Minecraft itself is not bundled. Java 8 and 21 are packaged with the release; suitable Java 17 and 25 runtimes can be downloaded or imported when needed. Newer 26.x rendering paths are experimental. Video capture, codecs, graphics compatibility and performance depend on the phone and Android version; CurseForge API access requires the user's own eligible API credentials. This is beta software; back up worlds before testing.

## Build from source

See [BUILDING.md](BUILDING.md) for the SDK/NDK requirements, exact commands, local developer signing and tests. The [repository guide](docs/REPOSITORY.md) explains the source layout and compatibility identifiers. Historical documents are collected in [docs/archive](docs/archive/README.md).

The release APK uses a separate signing identity. Do not expect your self-built APK to update an installed official Prism Mobile beta; use a test device/profile and export worlds and settings safely first.

## Status

**0.10.25 Beta**: Classic desktop interaction, menus, resizeable action pane, keyboard navigation and mouse actions. Game backends are unchanged. Physical keyboard, mouse and gameplay behavior require device testing.

[Detailed changelog](docs/CHANGELOG-DETAILS.md) · [Russian changelog](docs/CHANGELOG-RU.txt)

## License and credits

This is an independent community fork, **not an official Prism Launcher Android port**, and is not affiliated with Mojang or Microsoft.

Prism Mobile is distributed under [GNU GPL v3](LICENSE), with individual third-party assets and components subject to their own licenses. It is derived from [Zalith Launcher 1, pinned upstream revision ed8a5c8](https://github.com/ZalithLauncher/ZalithLauncher/tree/ed8a5c873b25f19d08aef5bdfc1084fd9aff836c), which is based on [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher). Desktop UI inspiration and selected icon assets are credited to [Prism Launcher](https://github.com/PrismLauncher/PrismLauncher). Original Prism artwork and license information are recorded in [third_party/prism94-icons](third_party/prism94-icons/NOTICE.md); SDL3 bridge attribution is in [third_party/glow-sdl](third_party/glow-sdl/NOTICE.md). Noto Sans font licensing is included in the assets.

See [source provenance and acknowledgements](docs/SOURCES.md), including the exact upstream project revision. All contributions and original authors' notices remain credited. No private signing keys, account information or Minecraft game files are included.

# Prism Mobile 0.10.25 Beta — Classic desktop workspace

Added a wide-window menu bar with real File, Instance, View, Tools and Help commands, persisted menu visibility and draggable action-pane width, keyboard accelerators, mouse double-click launch and right-click context actions, visible hover/focus feedback, keyboard table/menu navigation, and instance counts. Existing confirmation barriers and mobile controls remain in place. Nova and Next remain archived. Android desktop input guidance: https://developer.android.com/develop/ui/views/touch-and-input/input-compatibility-on-large-screens .

# Prism Mobile 0.10.24 Beta — Classic only

Classic is the only shipped appearance. Existing Modern, Nova and Next style files are ignored, not erased; the design picker and obsolete search entry have been removed. The archived concepts remain in the 0.10.23 and 0.10.18 release history. No game files or user settings are deleted.

# Prism Mobile 0.10.23 Beta — Nova visual refinement

Revised Nova after reviewing screenshots of the Android app: grouped navigation, selected-item rails, contrasted framed settings, consistent dropdown widths, calmer secondary controls and icon-supported actions. Library rows retain direct per-instance launch and edit. Resource pages show real Modrinth gallery thumbnails when available on wide layouts; missing images never create fabricated previews. Russian compact download numbers use powers of 1000 and locale-aware formatting. Classic and Next remain selectable. Game backends are unchanged.

# Prism Mobile 0.10.22 Beta — Nova workspace

- Rebuilt the primary library into a full-width list with per-instance Play, Edit and context actions. The selected instance is verified before dispatch; grid mode retains a compact action dock rather than a placeholder cover pane.
- Consistent main navigation across the library, catalog, settings and Skin Studio. Top-level switches return to the real launcher root, and settings categories become horizontal tabs or a compact chooser.
- Launcher preferences are collected into adaptive columns, with scale and icon editors opened from concise rows. Real Java, graphics, downloads, game and overlay settings remain accessible.
- Skin Studio uses the real shared pixel document and native 3D preview, with docked tools, swatches, part selection and editor controls on wide screens, and the original functional controls on narrow screens.
- Direct provider choices, local import and version actions in the catalog; project artwork comes from the actual provider. Existing settings, game engine, worlds and signing identity are preserved.

# Prism Mobile 0.10.21 Beta — Nova mobile design

- A distinct dark blue-graphite mobile workspace: 22dp pill commands, rounded navigation selections, softened modal surfaces, native ripple and short pressed feedback respecting Android animation settings.
- Catalog starts with full-width results. Project details and filters occupy space only when opened; rows have their own version-selection action, and local file import is directly accessible beside sorting.
- Shared windows use a mobile back action instead of the desktop close control. Home gives more width to the library, with rounded rows and compact primary actions. Classic and Next remain available.
- No game backend or existing preference values changed.

# Prism Mobile 0.10.20 Beta — Navigation and settings

- Nova settings separate graphics, Java, input, HUD and storage/downloads, with searchable actual destinations and contextual links to mobile options.
- Narrow windows offer a named category chooser; search is next to the page title and a duplicate footer is removed. Persistent boolean settings use native switches. Java selection offers automatic, ask-at-launch and a specific runtime in a single picker.
- Common instance actions stay visible; occasional file/export/copy/delete actions sit under a single anchored menu. The in-game menu separates diagnostics from other commands.
- Classic and Next remain selectable. Game engine and existing preference values are unchanged.

# Prism Mobile 0.10.19 Beta — Nova / Split

- New native list/detail library, silver primary actions, graphite surfaces, restrained rounded controls, and custom line navigation glyphs.
- Portrait layout uses a bottom navigation bar and compact selected-instance details; landscape uses a split profile inspector, real local cover and existing launch/edit controls.
- Modern removed from the style picker. Previous Modern and Next settings migrate to Nova on upgrade; Classic choices stay intact. Next remains an optional personalized workspace.
- Shared native windows, menus, fields, download browsers, game drawers and Android auxiliary screens use the Nova palette; project artwork and gameplay controls are not recolored.
- Actual instance actions, local covers and existing game/recording functionality are preserved. No promotional screenshots or sample instances are bundled.

# Prism Mobile 0.10.18 Beta — Prism Next

- Third optional home design which keeps Classic and Modern preferences separate. Color accents, background tones, local custom wallpaper, transparency, compact instances, optional monitoring/skin panel and subtle transitions.
- User-selected image covers are stored separately from instance data. A bounded read-only last-screenshot fallback is available; local images are not uploaded.
- Responsive dashboard with available RAM, battery temperature, thermal status, advertised graphic APIs and selected-instance last measured benchmark (not fabricated live FPS).
- Interactive 3D preview opens the existing Skin Studio; cached/draft skins are copied read-only.

# Prism Mobile 0.10.17 Beta — Interface refinement

- A flatter Modern layout with square list selection, quiet graphite surfaces, restrained borders, compact rows and underlined tabs.
- Settings and in-game tools use simple section dividers instead of nested cards. Resource search, download rows and the home action strip are more compact.
- Skin Studio groups file operations in a File menu, keeping Save copy and Export PNG visible. No skin editor functions removed.
- Classic remains available; engine, runtime and gameplay functionality are unchanged.

# Prism Mobile 0.10.16 Beta — Skin Studio

- Open Skin Studio from Help and tools or account settings, without requiring an account.
- Actual textured cuboid preview, rotate/pinch, classic/slim arms, base/outer transparency, face and atlas selection. Paint on the enlarged 2D face or directly on the visible 3D texture.
- Brush, eraser, bounded fill, eyedropper, custom hex colors, adjustable brush, per-face mirror, per-stroke undo/redo and recoverable local drafts.
- Import 64×64 and mirrored legacy 64×32 PNGs; separate local library and explicit PNG export. Cached account skins are read-only input copies. No upload or claim of altering the live Minecraft account skin.

# Prism Mobile 0.10.15 Beta — Split branding

- New flat monochrome Split mark across launcher, adaptive and legacy Android icons, system theme icon, notifications, game overlay, splash, settings, About, and GitHub branding.
- Original Prism, grass block and minimized cube remain optional launcher icon aliases.
- No changes to saved worlds, game runtimes, recording, performance or controls.

# Prism Mobile 0.10.14 beta
Independent unofficial GPL-3.0 Android Minecraft Java launcher based on Zalith Launcher 1 at commit ed8a5c873b25f19d08aef5bdfc1084fd9aff836c; not an official Prism Launcher product.


## 0.10.14: selectable Modern interface
Verified full ARM64 assembleDebug, lintVitalDebug, existing signing identity and APK zip alignment. Final no-cat/no-news build passed all 294 automated tests / 95 suites, no failures, errors or skips. APK SHA-256 4ecf72d1b3d5c6d9845133b9206b45183cd02437cc4ce571ca0cfb9e3345b3e3.
- Switch between Classic desktop Prism and Modern mobile design under Launcher → User Interface → Interface design. Classic remains the default. Appearance persists across launcher and game processes independently of renderer resolution and launcher scale; do not change style during active game/tasks.
- Modern graphite/blue palette inspired by desktop Prism colors, responsive left navigation, rounded selected rows and restrained primary buttons, short-screen and portrait adaptations.
- Home: real list/grid, account, add/settings/help, filter and action tray. Removed decorative cat and news ticker in both designs; actual update center and playtime status remain. Creation/editor: modern search/filter controls, version rows, loader selector and actual instance tables. Resource browser: populated rows, search/sort/filters, previews, file selection and install dialogs. Files, accounts, layouts and media gallery: real card/grid/rail presentations. Gameplay: adaptive left navigation/tabs, actual bound video/control/overlay dialogs, plain draggable gear preserved. Auxiliary panels: review hub, recovery, driver, updates and mobile settings have modern sections. Common modal, popup and native-widget styling applied across other launcher screens.
- All existing game, recording and management functionality retained. Physical phone visual and input checks remain necessary; screenshots are native test renders, not gameplay footage. Minecraft itself is not restyled.

## 0.10.13: review build — practical game tools
Verified full ARM64 assembleDebug, lintVitalDebug, signing certificate and alignment. All 276 unique automated tests passed (275 on whole-suite run, one corrected attached-activity touch fixture on targeted rerun; same APK digest). 89 suites, no remaining failures/errors/skips. APK SHA-256 c2e56864cee4fcaee4af76340e7e9f31a533a12a577d18aa13985b83b6ec0088.
- Tools Hub reachable from Help and Launcher settings; native Prism styling, by-instance selection, real dialogs and actions.
- Game Booster: explicit measured baseline/after comparison using existing 60-second FPS benchmark, fresh compatible timing source/driver/profile, recommendation with user-confirmed isolated profile changes and reversible restore. Resolution changes distinguished; no predicted gain.
- Live performance overlay: opt-in color and integrated controls for real telemetry, recording and replay; encoder resolution ceiling, bitrate, H.264/HEVC preference with capability fallback, capture-only audio attenuation, reported selected encoding and actual saved clip dimensions/cadence. Hardware performance and audio not verified on physical phone.
- Compatibility wizard: metadata-driven Java, renderer and driver advice, confirmed pinned Java download, per-instance reversible choices, links to test-world graphics checks. Capability is not proof of correct world presentation.
- Optimized Modrinth pack catalog: genuine version/project/release search, performance/quality filters, selected stable client release with integrity hashes; normal isolated installation. Fixed vanilla-only .mrpack, server-only download skipping and staged import, no overwrite. Preserves imported custom manifests even when a folder name coincides with another listed official version.
- Recovery center: check official vanilla client/library/asset hashes, confirmed staged restore only of verified downloadable files, separate isolated vanilla recovery profile and local log analysis. Modded custom client and worlds remain untouched.
- Mobile options: supported same-resolution Android display-mode requests, current-memory headroom suggestion, battery/stable/max profile choices, real thermal-adaptive GL opt-in, X/Y mouse/touch/gyro and gyro jitter controls, safe portable profile transfer. Device behavior must be tested separately.
- Update status and short failure backoff instead of 12h throttle on failed read. Russian mobile touch targets, responsive layout and coordinate-tap regression checks. Full ARM64 APK, same signing identity. No promise of universal version support or physical FPS.

## 0.10.12: consistent desktop-style design
Verified: full ARM64 assembleDebug, lintVitalDebug, 240 unit/Robolectric tests (75 suites; zero failed, errors or skipped). APK SHA-256 d843451b074f3db752a62fce326c02bef3b7ecd0b32b65da238a582989358a8c.
- Flat Qt-style surfaces across the real launcher widgets, settings, menus and modal dialogs; compact square frames, restrained typography and no decorative oversize action cards.
- Commands use neutral surfaces, blue focus/primary outlines and explicit pressed/disabled states. Tabs use a narrow accent line; lists retain clear selected-row highlighting.
- Grouped settings use the same background as their containing page. Wrap-content commands adapt long labels and are not stretched unnecessarily.
- The driver manager uses native radio-style choice rows with concise adjacent details, while progress tasks and game subsections use simple rows and separators.
- Existing launcher data, signing identity, runtime capabilities and settings are preserved. No new claim of physical phone compatibility.

## 0.10.11: extended mobile gaming tools
Verified: full ARM64 assembleDebug, lintVitalDebug, 237 unit/Robolectric tests (74 suites; zero failed, errors or skipped). APK SHA-256 dab06a867fe87e883741e4202020b4a574da131af7887b5b03dcf307fa6782fa.
- Experimental adaptive render resolution for completed OpenGL buffer swaps: target 30/45/60/90/120 FPS, adjustable 50–90% minimum scale, bounded hysteresis and Android 10+ thermal status. Off by default; pauses in menus, benchmarks, recording, and instant replay. Native Vulkan excluded. Existing exact resolution/aspect and input geometry kept.
- Opt-in rolling instant replay in the in-game Video tab: 15/30/60 seconds, game-only picture + optional eligible internal audio, keyframe-aligned encoded ring, bounded memory, MP4 save while armed, discarded on pause/exit. Up to 720p/30 FPS separately from normal recording, which retains its 120 FPS selector. Shorter clips are possible.
- Instance snapshots and safe rollback by independent isolated copy; mods/configuration, optional worlds, local archive and export/import via Android Storage Access Framework. Manual Google Drive/provider transfer also resolves duplicate names by creating a separate copy. No background bidirectional cloud sync or hidden uploads.
- Shader/resource pack manager within instance editor: local metadata, Modrinth search/version selection, pinned SHA-1/SHA-512/length verification, update backup and compatible files. Existing CurseForge download browser retained; unknown local/provider compatibility is not guessed.
- Server center: bounded Java server-list status/ping, online count, favorite, editable isolated servers.dat, preservation of unknown tags and conflict-safe writes; shared game folders read-only. Quick join passes a one-time server target using modern quickPlayMultiplayer or recognized legacy arguments. SRV when supported; actual Minecraft connection still needs device testing.
- Launcher update center: user-selected private Drive manifest through the system file picker (persisted only on explicit request, read only), or configurable direct HTTPS JSON channel. Opt-in launch check, history, APK staging and package/version/installed signature verification, exact manifest SHA-256 and length, Android installer confirmation. No upstream APK channel or silent install. Private Drive provider availability/sync and installer behavior still require physical testing.
- Opt-in radial touch wheel with eight editable actions and Survival/PvP layouts, sends ordinary paired key events only, no macros. New editable survival preset. 
- GPU driver inventory: Android system Vulkan, bundled Mesa 24.3.4 on supported Adreno, compatible installed FCL driver plugins with extracted ARM64 ELF header validation, per-instance/global selection and previous choice rollback. Force/explicit drivers respect explicit selection; no arbitrary ZIP downloads, unverified native code or automatic driver changes. GPU API flags are not proof of correct terrain rendering.
- All existing full ARM64 capabilities retained. Physical gameplay, actual adaptive FPS, replay/audio, live provider downloads, cloud access, driver behavior, and server join remain device-validation items.

## 0.10.10: game audio
- Optional internal game sound, enabled by default on Android 10+. Uses Android AudioPlaybackCapture scoped to this app UID, with OS permission and a recording-only media projection foreground service. No virtual display or microphone input. AAC-LC stereo 48 kHz at 160 kbps in the same MP4. Audio and existing game surface video share a monotonic origin, bounded buffers and a single muxer. Explicit result if sound is missing, silent or partial; video-only recording remains available. Verified assembleDebug/lintVitalDebug, all 203 automated tests across 63 suites passed. Actual audio playback capture/codec and A/V sync on a physical Android device still need testing.

## 0.10.9 hotfix
- Fix version table touch handling: cell labels no longer consume tap events, and selection updates without recreating the list. Retain the selected version across manifest refresh when present. New regression test dispatches real touch events through the new-instance screen and verifies the installation arguments. Verified assembleDebug/lintVitalDebug and all 198 automated tests (62 suites, zero failures, errors or skips); no physical device test.

## Second overnight pass (0.10.8)
- Adaptive density preference: automatic desktop spacing in sufficiently wide landscape windows, comfortable mode, explicit compact desktop mode (wide screens only), independent of launcher scale; tighter groups, flatter framing, tabs/navigation and version tables with readable data and real actions.
- Portrait home grid now uses the full viewport width; instance actions reflow into a horizontal touch strip, preserving actual launch, account, export and other callbacks. Wide landscape stays desktop-style. 
- Bounded in-memory instance bitmap cache (4 MiB default, 256 px maximum decoded dimensions), reuses unchanged icons on selection, invalidates by size/mtime, no disk cache. Oversized files rejected and failures cached.
- Physical controller profiles per instance: independent menu/game mapping copies, explicit save or return to inherited global configuration; actual launch selects the proper instance profile, draft survives rotation, no global changes. Physical controller validation pending.
- Storage Health: actual volume free/total and exact measured whitelisted regenerable cache categories only (string metadata, addon parsed metadata, native extraction and LWJGL extraction). None chosen by default; confirmation and idle checks, skip symlink/changed/new files, no worlds/mods/backups/runtime/account/key deletion, no automatic cleaning. Legacy cleanup entry routes to safe dialog.

## Night release changes (0.10.7)
- Home grid/list toggle, sorting by name/recently opened/playtime within groups, favorites, search by name/version/group, local per-instance foreground game-activity timing from this version, clear filters and fold groups. Action state follows background tasks. Real launch-options menu and safe portable export default; whole-folder archive requires explicit warning/confirmation.
- Real Prism-style windows reflow side actions into a horizontal scrollable strip on narrow screens, accessible table rows and empty/filter states, resizable toolbars/footers, keyboard-aware search and popup bounds. Preserve the desktop layout and native interactions.
- Graphics Check center: actual reported Android/GPU features and selected version's renderer/Java configuration; recent matching-run logs separately from predictions; manually confirmed visible terrain, sanitized local report, verified official Mojang 26.3/26.4.1 metadata for fresh isolated vanilla test instances. Existing profiles/worlds are never altered; actual games are downloaded via the existing normal launch route. Latest benchmark summary distinguished by source.
- Explicit real FPS benchmark: enter world and confirm visible terrain, 5-second warmup then 60 seconds of real observations with labeled GL-completed swaps or TextureView updates, median and p95 inter-frame interval. Cancels if paused, recording, source lost/changed, insufficient data, render dimensions or launch conditions change. Last successful local per-instance result, no automatic profile changes or incompatible-source rankings. Not a physical GPU timer.
- Modpack Workshop: dependency provider map, explicit per-instance file SHA-512 version pins, skip pinned update lookup, detect unexpected drift; metadata-only client .mrpack export for exact matched Modrinth files verified by SHA1/SHA512/length and loader/game compatibility, strict CDN URLs. No third-party mod JARs uploaded/bundled; unknown/incompatible entries block export, no server pack claim. Excludes disabled mods and configs/worlds/packs.
- Global settings actual bilingual search jumps to real pages/fields; Java installed/on-demand inventory checks arch and JVM library, confirm background approved Java 17/25 downloads. Global FPS monitor appearance controls, compact account status and Java lists; no live physical Java download test.
- Instance editor shows actual declared LWJGL/Java/loader metadata, worlds from bounded local NBT metadata, servers.dat read-only address copy, selected screenshot preview, latest bounded log tail including compressed logs, search/refresh, draft retention and selective isolated clone/template preserving selected categories and never overwriting existing names.
- Download/resource screens: real all-active-task status, per-task stages and determinate/indeterminate progress, correct listener lifecycle, filter application/retry and stable pagination. Adaptive resource browser, colored game menu tabs and sections, monitor-first, readable memory warning and progress.
- File manager signs/sort names/sizes/dates, narrow actions; layout manager explicit selection/default filename and search clear without auto-selecting an unrelated layout; bounded worker-decoded actual screenshot thumbnails with fallback and responsive gallery More menu.
- All existing full ARM64 capabilities and previously delivered features retained. Physical phone rendering, benchmark metrics, picker/live provider transfers, gamepad hardware and actual startup not verified by automated tests.

## Prior release changes (0.10.6)
- Adjustable in-game performance overlay scale (50–150%, 10% steps), opacity (20–100%), one-shot drag repositioning with stored normalized coordinates and reset, compact FPS-only mode. Resizing does not restart FPS sampling, and compact mode stops unused memory/temperature sampling. The overlay consumes touches only during explicitly requested repositioning.
- Per-instance graphics recommendation profile (inherit/disabled/FPS/balanced/quality), persisted and applied at game launch, and individual editable touch-control layout. Instances using a shared game directory naturally share Minecraft options; physical key mappings are still global.
- Before modpack installation, optionally select an existing source instance. All of its eligible worlds are backed up and verified by default before installing to a new name. Source is never overwritten; failed backups prevent installation. Added path validation on archive entries and download manifests.
- Manual transfer: Help → Transfer between devices. Android Storage Access Framework can export/import instance archives and a safe subset of launcher preferences using a file provider such as Drive, or local storage. Import creates a new isolated instance, not an overwrite; optional worlds/configs and normalized touch layout. Known launcher credentials, raw settings, API keys, Java paths and device-dependent renderer/heap settings excluded. Third-party world, mod and config contents can still hold personal data. No continuous cloud sync or physical-device provider test.

## Preserved 0.10.5 features
- Opt-in in-game monitoring: real completed buffer swaps and bounded monotonic frame intervals; distinct Android TextureView buffer observations as fallback, unknown if no supported observation; game-process PSS, device memory, battery temperature and Android thermal status. Disabled by default, suspended when paused, separate from recording surface. No fabricated values or CPU temperature claims.
- Smart FPS/Balanced/Quality/Off profiles: recommendations from RAM tier and display workload, explicit user confirmation, actual effective JVM heap, Minecraft options journal, preserve changed manual settings and exact custom resolution. No claimed benchmark or guaranteed FPS gains.
- Mod manager: local static checks for declared required IDs, duplicates, disabled required mods and unconditional conflicts in recognized metadata (Fabric/Quilt/Forge/NeoForge), safe enable/disable without overwrite, exact SHA-1 Modrinth update lookup with game/loader filters. Unknown files including CurseForge-only remain unknown; no automatic install or update. User-triggered update lookup sends file hashes, not mod files.
- Native controls manager with four real editable v8 presets (Classic, PvP, Minimal, physical gamepad), bounded validated JSON import/export, default choice, separate in-menu and in-game remapping, physical Android controller detection/event probe and repaired mapping persistence.
- Media gallery: per-instance screenshots plus shared launcher recordings, true in-app image/video previews, system player fallback, export through Android document picker, share with read-only URI, confirm deletion, no new broad storage permissions. Pre-Q recorder publishes finished files only.
- Local crash diagnostics: bounded, privacy-filtered last-game and instance logs/crash reports, separate timestamps, technical markers and specific Russian/English advice for supported categories; unknown findings remain unknown, no upload or alteration. Entry from Help and tools and ErrorActivity.
- Four Android icon choices: independent Prism Mobile default, original Prism 9.4 desktop logo (CC BY-SA 4.0), original voxel grass block and minimal cube. Actual manifest launcher aliases; choose/apply in Settings > Launcher > Interface. App label stays Prism Mobile, explicit SplashActivity/instance shortcuts remain enabled, launcher cache may delay refresh.

All prior full ARM64 runtime, recording and resolution functionality, experimental modern game backend, CurseForge downloads, and optional resource reload mitigation remain. Physical device compatibility and network downloads remain unverified; screenshots are Android test widget fixtures.

## Source and credits
- Zalith1 https://github.com/ZalithLauncher/ZalithLauncher/tree/ed8a5c873b25f19d08aef5bdfc1084fd9aff836c
- Official Prism mod downloader https://prismlauncher.org/wiki/help-pages/mod-platform/ and modpack workflow https://prismlauncher.org/wiki/getting-started/download-modpacks/
- Official Prism interface https://prismlauncher.org/wiki/help-pages/launcher-settings/ and https://prismlauncher.org/wiki/help-pages/instance-version/ , release 12.0.0 https://prismlauncher.org/news/release-12.0.0/ , original 9.4 icon sources https://github.com/PrismLauncher/PrismLauncher/tree/9.4
- Official CurseForge Core API https://docs.curseforge.com/rest-api/ ; developer portal https://console.curseforge.com/
- Glow SDL3 shim/LWJGL https://github.com/Vera-Firefly/Pojav-Glow-Worm/tree/cca3d3f8c7153a6b622072da22ecdef018ad878d
- Flame SDL3 LWJGL Android https://github.com/FlameLaunchers/FlameLauncher-SDL3/releases/tag/lwjgl-v3.4.3-1 ; native components https://github.com/FlameLaunchers/FlameLauncher-Android/tree/a7aa49341eddefac612d33c412caf00952cc8cb0
- Android memory/temperature/controller guidance: https://developer.android.com/reference/android/os/Debug.MemoryInfo ; https://developer.android.com/reference/android/os/BatteryManager#EXTRA_TEMPERATURE ; https://developer.android.com/games/sdk/game-controller/controller-input
- Modrinth exact file-hash update endpoint https://docs.modrinth.com/api/operations/getlatestversionsfromhashes/ ; Fabric metadata https://wiki.fabricmc.net/documentation%3Afabric_mod_json ; Quilt metadata https://github.com/QuiltMC/rfcs/blob/main/specification/0002-quilt.mod.json.md ; Forge https://docs.minecraftforge.net/en/latest/gettingstarted/modfiles/ ; NeoForge https://docs.neoforged.net/docs/gettingstarted/modfiles/
- Original Prism 9.4 logo source (CC BY-SA 4.0, see included original SVG and notices): https://github.com/PrismLauncher/PrismLauncher/blob/385bb500b9195765a6e6fb5c81855b24eb48bf91/program_info/org.prismlauncher.PrismLauncher.svg
- Mojang official metadata https://piston-meta.mojang.com/mc/game/version_manifest_v2.json
- Modrinth pack format https://support.modrinth.com/en/articles/8802351-modrinth-modpack-format-mrpack and exact version files https://docs.modrinth.com/api/operations/versionsfromhashes/
- Mojang Vulkan and chunk diagnostics https://www.minecraft.net/en-us/article/minecraft-java-edition-26-2 and https://www.minecraft.net/en-us/article/minecraft-java-edition-26-4
- Android game optimization https://developer.android.com/games/optimize and presentation timing caveat https://docs.vulkan.org/refpages/latest/refpages/source/VkPastPresentationTimingGOOGLE.html
- Prism instance copy https://prismlauncher.org/wiki/help-pages/instance-copy/ and version table https://prismlauncher.org/wiki/help-pages/instance-version/
- Android Bitmap caching https://developer.android.com/topic/performance/graphics/cache-bitmap and controller input https://developer.android.com/games/sdk/game-controller/controller-input
See preserved third_party licenses and notices. No private signing credentials or user logs included.

## Build and verification

See [BUILDING.md](../BUILDING.md) for the public checkout build instructions.

The distributed 0.10.14 Beta ARM64 APK is 83,852,532 bytes, SHA-256 `4ecf72d1b3d5c6d9845133b9206b45183cd02437cc4ce571ca0cfb9e3345b3e3`, versionCode 10000026. 294 automated tests / 95 suites passed on the release build. Physical Android validation remains outstanding.

# Prism Engine 0.11.0 (experimental)

Select **Prism Engine (Auto GPU)** in Settings → Graphics → Renderer (or in the
instance renderer override). It resolves the effective renderer in the game
process; existing explicit selections are not migrated. The uploaded options
file and all graphics quality settings remain untouched. Auto is a capability
policy, not a measured device performance ranking.

- GPU family is detected from a tiny GLES renderer probe, not the SoC name.
  Known Adreno, Mali/Immortalis, Xclipse and PowerVR routes use system Vulkan
  for compatible modern desktop OpenGL games. Native Vulkan is selected only
  with matching modern Minecraft metadata and advertised Vulkan 1.2; explicit
  OpenGL preferences are preserved. Legacy and unavailable routes use GL4ES.
- The system Vulkan driver is chosen for automatic Vulkan routes (including
  Adreno 8xx) rather than forcing the older bundled Turnip.
- The Mesa shader-cache directory is isolated by renderer/driver/Android build/
  library stamp; Mesa's own cache handles compiled content. Limit is 128 MB per
  renderer key. Android can reclaim its private cache. Existing custom cache
  settings are respected.
- Desktop EGL plugin support (including the FCL-compatible Kopper protocol)
  requests a desktop OpenGL EGL config, not an ES2 config. Compatible installed
  plugins can be explicitly selected; no plugin is silently downloaded or loaded
  by Auto. A direct EGL surface avoids the OSMesa CPU lock/readback route.
  Kopper libraries are not bundled in this release. Device testing is required.
- The existing 60-second FPS benchmark now reports 1% low (reciprocal of mean
  of the slowest 1% of observed frame intervals). Real GL swaps and texture
  updates remain different observation sources, never falsely equated.

## Comparison

1. Disable game recording, stay in the same world and scene, and keep the
   render resolution, distance, textures, shaders, FPS limit and display mode
   identical; switch only renderer. Use the existing benchmark after warmup.
2. Run old and new back-to-back, then repeat after heat settles. Record observed
   FPS, 1% low and the timing source. No FPS gain is promised without device QA.
3. If terrain is invisible or shows artifacts, revert the renderer. The automatic
   option never rewrites options.txt or deletes worlds.

References: [Mesa Zink](https://docs.mesa3d.org/drivers/zink.html),
[Mesa cache](https://docs.mesa3d.org/envvars.html),
[FCL](https://github.com/FCL-Team/FoldCraftLauncher), and
[Ironized Zink plugin protocol](https://github.com/GoyDevv/IronizedZink).

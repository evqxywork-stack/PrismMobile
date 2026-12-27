#!/usr/bin/env python3
"""Verify the standalone ARM64 package contains both baseline embedded JREs and all renderers."""
import pathlib
import sys
import zipfile

apk = pathlib.Path(sys.argv[1])
with zipfile.ZipFile(apk) as z:
    names = set(z.namelist())
    for java in (8,21):
        for part in ("version","bin-arm64.tar.xz","universal.tar.xz"):
            assert f"assets/components/jre-{java}/{part}" in names, (java,part)
    for lib in ("libpojavexec.so","libSDL3.so","libgl4es_114.so","libOSMesa_2121.so","libOSMesa_2300d.so","libOSMesa_8.so","libvirgl_test_server.so","libvulkan_freedreno.so","libGLESv2_angle.so"):
        assert "lib/arm64-v8a/" + lib in names, lib
    assert not any(n.startswith("lib/") and not n.startswith("lib/arm64-v8a/") for n in names)
    for v in ("3.4.1","3.4.3"):
        assert f"assets/components/lwjgl-modern/{v}/manifest.json" in names
    assert z.testzip() is None
print(f"Verified standalone ARM64 APK ZIP: {apk.stat().st_size:,} bytes")

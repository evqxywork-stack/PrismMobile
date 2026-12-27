#!/usr/bin/env python3
"""Regenerate Android Split branding from the selected, committed SVG assets."""
from pathlib import Path
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont
ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "ZalithLauncher/src/main/res"
BRAND = ROOT / "docs/branding"
SOURCE = ET.parse(BRAND / "02-split-silver.svg").getroot()
PATHS = [(i.attrib["fill"], i.attrib["d"]) for i in SOURCE if i.tag.endswith("path")]
assert len(PATHS) == 2
def vector(size, adaptive=False, mono=False):
    opening = (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{size}dp" android:height="{size}dp" android:viewportWidth="128" android:viewportHeight="128">\n')
    body = "".join(f'    <path android:fillColor="{("#FFFFFF" if mono else color)}" android:pathData="{path}"/>\n' for color,path in PATHS)
    if adaptive:
        body='    <group android:scaleX="0.65625" android:scaleY="0.65625" android:translateX="22" android:translateY="22">\n'+body+'    </group>\n'
    return opening+body+"</vector>\n"
(RES/"drawable/prism_mobile_mark.xml").write_text(vector(48))
(RES/"drawable/prism_mobile_adaptive.xml").write_text(vector(108,adaptive=True))
(RES/"drawable/prism_mobile_monochrome.xml").write_text(vector(108,adaptive=True,mono=True))
(RES/"drawable/prism_mobile_notification.xml").write_text(vector(24,mono=True))
(RES/"drawable/prism_mobile_icon_background.xml").write_text('<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle"><solid android:color="#171B20"/></shape>\n')
for name in ("ic_launcher","ic_launcher_round"):
    (RES/"mipmap-anydpi-v26"/f"{name}.xml").write_text('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@drawable/prism_mobile_icon_background"/>\n    <foreground android:drawable="@drawable/prism_mobile_adaptive"/>\n</adaptive-icon>\n')
    (RES/"mipmap-anydpi-v33").mkdir(exist_ok=True)
    (RES/"mipmap-anydpi-v33"/f"{name}.xml").write_text('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@drawable/prism_mobile_icon_background"/>\n    <foreground android:drawable="@drawable/prism_mobile_adaptive"/>\n    <monochrome android:drawable="@drawable/prism_mobile_monochrome"/>\n</adaptive-icon>\n')
# Legacy densities use the same selected asset and safe margins, with antialiased masks.
full = Image.open(BRAND/"02-split-android.png").convert("RGBA")
mark = Image.open(BRAND/"02-split-silver.png").convert("RGBA")
adaptive = Image.new("RGBA",(512,512)); adaptive.paste(mark.resize((336,336),Image.Resampling.LANCZOS),(88,88))
for name in ("mdpi","hdpi","xhdpi","xxhdpi","xxxhdpi"):
    group = RES/f"mipmap-{name}"
    for filename in ("ic_launcher.png","ic_launcher_round.png","ic_launcher_foreground.png"):
        target=group/filename
        size=Image.open(target).size
        if filename.endswith("foreground.png"):
            frame=adaptive.copy()
        else:
            frame=full.copy()
            mask=Image.new("L",frame.size)
            draw=ImageDraw.Draw(mask)
            if filename.endswith("round.png"): draw.ellipse((0,0,511,511),fill=255)
            else: draw.rounded_rectangle((0,0,511,511),radius=118,fill=255)
            frame.putalpha(mask)
        frame.resize(size,Image.Resampling.LANCZOS).save(target)
# Wordmark for the legacy About page and public repository.
bar=Image.new("RGBA",(800,170)); d=ImageDraw.Draw(bar)
logo=mark.resize((144,144),Image.Resampling.LANCZOS)
bar.alpha_composite(logo,(18,13))
font=ImageFont.truetype(str(ROOT/"ZalithLauncher/src/main/assets/dotcraft-fonts/NotoSans-Bold.ttf"),71)
d.text((178,85),"Prism Mobile",font=font,fill="#EEF0F2",anchor="lm")
bar.save(RES/"drawable/app_name_title.png")
# Put the launcher-mask rendition in the repository header; preserve original SVG source.
mask=Image.new("L",full.size);ImageDraw.Draw(mask).rounded_rectangle((0,0,511,511),radius=118,fill=255)
full.putalpha(mask);full.save(BRAND/"split-repository.png")

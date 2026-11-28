#!/usr/bin/env python3
"""Generate every Halotap app icon from the one design below.

    python3 scripts/app-icon.py

Writes docs/app-icon.svg, the Apple asset-catalog PNGs, docs/play-icon.png, and the Android
adaptive, monochrome and legacy launcher icons for both androidApp and wearApp.
Needs cairosvg and Pillow.
"""
import io
import math
import os

import cairosvg
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

NAVY_LIGHT, NAVY_DARK = "#1F2738", "#0B0E14"
AMBER_LIGHT, AMBER_DARK = "#FFD54A", "#FF8A00"
DOT_TOP, DOT_BOTTOM = "#FFCB3D", "#FF9A00"
GLOW = "#FFB300"

# On a 1024 canvas: a countdown arc with a gap at the top left, around the point you hold.
RING_RADIUS, RING_WIDTH, DOT_RADIUS = 300, 84, 112
ARC_START, ARC_SWEEP = -90, 300
GLOW_RADIUS = DOT_RADIUS * 2.1
TRACK_ALPHA, GLOW_ALPHA = 0.07, 0.30


def scaled(size, visible=None):
    """Geometry for a canvas of `size`, where the middle `visible` units show the 1024 design."""
    visible = visible or size
    k = visible / 1024
    return {
        "c": size / 2, "k": k, "r": RING_RADIUS * k, "w": RING_WIDTH * k,
        "dot": DOT_RADIUS * k, "glow": GLOW_RADIUS * k,
        "top": (size - visible) / 2, "visible": visible,
    }


def arc_path(c, r):
    a0, a1 = math.radians(ARC_START), math.radians(ARC_START + ARC_SWEEP)
    large = 1 if ARC_SWEEP > 180 else 0
    return (f"M{c + r * math.cos(a0):.3f},{c + r * math.sin(a0):.3f} "
            f"A{r:.3f},{r:.3f} 0 {large},1 {c + r * math.cos(a1):.3f},{c + r * math.sin(a1):.3f}")


def svg(size=1024):
    g = scaled(size)
    c, r, w, dot = g["c"], g["r"], g["w"], g["dot"]
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 {size} {size}">
  <defs>
    <radialGradient id="bg" gradientUnits="userSpaceOnUse" cx="{c}" cy="{size * 0.35}" r="{size * 0.8}">
      <stop offset="0" stop-color="{NAVY_LIGHT}"/><stop offset="1" stop-color="{NAVY_DARK}"/>
    </radialGradient>
    <radialGradient id="glow" gradientUnits="userSpaceOnUse" cx="{c}" cy="{c}" r="{g['glow']}">
      <stop offset="0" stop-color="{GLOW}" stop-opacity="{GLOW_ALPHA}"/>
      <stop offset="1" stop-color="{GLOW}" stop-opacity="0"/>
    </radialGradient>
    <linearGradient id="arc" gradientUnits="userSpaceOnUse" x1="{c + r}" y1="{c - r}" x2="{c - r}" y2="{c + r}">
      <stop offset="0" stop-color="{AMBER_LIGHT}"/><stop offset="1" stop-color="{AMBER_DARK}"/>
    </linearGradient>
    <linearGradient id="dot" gradientUnits="userSpaceOnUse" x1="{c}" y1="{c - dot}" x2="{c}" y2="{c + dot}">
      <stop offset="0" stop-color="{DOT_TOP}"/><stop offset="1" stop-color="{DOT_BOTTOM}"/>
    </linearGradient>
  </defs>
  <rect width="{size}" height="{size}" fill="url(#bg)"/>
  <circle cx="{c}" cy="{c}" r="{r}" fill="none" stroke="#FFFFFF" stroke-opacity="{TRACK_ALPHA}" stroke-width="{w}"/>
  <circle cx="{c}" cy="{c}" r="{g['glow']}" fill="url(#glow)"/>
  <path d="{arc_path(c, r)}" fill="none" stroke="url(#arc)" stroke-width="{w}" stroke-linecap="round"/>
  <circle cx="{c}" cy="{c}" r="{dot}" fill="url(#dot)"/>
</svg>
"""


def render(size):
    return Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg(1024).encode(),
                                                  output_width=size, output_height=size)))


def write(path, text):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w") as f:
        f.write(text)


def save_png(image, path):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    image.save(full, optimize=True)


def argb(hex_rgb, alpha=1.0):
    return f"#{round(alpha * 255):02X}{hex_rgb.lstrip('#')}"


def vector(body):
    return f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
{body}</vector>
"""


def gradient(attr, kind, items, **coords):
    attrs = "".join(f'\n                android:{k}="{v:.3f}"' for k, v in coords.items())
    stops = "".join(f'\n                <item android:offset="{o}" android:color="{col}" />' for o, col in items)
    return f"""        <aapt:attr name="android:{attr}">
            <gradient
                android:type="{kind}"{attrs}>{stops}
            </gradient>
        </aapt:attr>
"""


def android_background():
    a = scaled(108, 72)
    body = f"""    <path android:pathData="M0,0h108v108h-108z">
{gradient("fillColor", "radial", [(0, NAVY_LIGHT), (1, NAVY_DARK)],
          centerX=54, centerY=a["top"] + 0.35 * a["visible"], gradientRadius=0.8 * a["visible"])}    </path>
"""
    return vector(body)


def circle_path(c, r):
    return f"M{c - r:.3f},{c:.3f} a{r:.3f},{r:.3f} 0 1,0 {2 * r:.3f},0 a{r:.3f},{r:.3f} 0 1,0 {-2 * r:.3f},0"


def android_foreground():
    a = scaled(108, 72)
    c, r, w, dot = a["c"], a["r"], a["w"], a["dot"]
    body = f"""    <path
        android:pathData="{circle_path(c, r)}"
        android:strokeColor="{argb('#FFFFFF', TRACK_ALPHA)}"
        android:strokeWidth="{w:.3f}" />
    <path android:pathData="{circle_path(c, a['glow'])}">
{gradient("fillColor", "radial", [(0, argb(GLOW, GLOW_ALPHA)), (1, argb(GLOW, 0))],
          centerX=c, centerY=c, gradientRadius=a["glow"])}    </path>
    <path
        android:pathData="{arc_path(c, r)}"
        android:strokeWidth="{w:.3f}"
        android:strokeLineCap="round">
{gradient("strokeColor", "linear", [(0, AMBER_LIGHT), (1, AMBER_DARK)],
          startX=c + r, startY=c - r, endX=c - r, endY=c + r)}    </path>
    <path android:pathData="{circle_path(c, dot)}">
{gradient("fillColor", "linear", [(0, DOT_TOP), (1, DOT_BOTTOM)],
          startX=c, startY=c - dot, endX=c, endY=c + dot)}    </path>
"""
    return vector(body)


def android_monochrome():
    a = scaled(108, 72)
    c, r, w, dot = a["c"], a["r"], a["w"], a["dot"]
    body = f"""    <path
        android:pathData="{circle_path(c, r)}"
        android:strokeColor="#40FFFFFF"
        android:strokeWidth="{w:.3f}" />
    <path
        android:pathData="{arc_path(c, r)}"
        android:strokeColor="#FFFFFFFF"
        android:strokeWidth="{w:.3f}"
        android:strokeLineCap="round" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{circle_path(c, dot)}" />
"""
    return vector(body)


ADAPTIVE = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def masked(image, size, round_icon):
    icon = image.resize((size, size), Image.LANCZOS).convert("RGBA")
    mask = Image.new("L", (size * 4, size * 4), 0)
    draw = ImageDraw.Draw(mask)
    if round_icon:
        draw.ellipse((0, 0, size * 4 - 1, size * 4 - 1), fill=255)
    else:
        draw.rounded_rectangle((0, 0, size * 4 - 1, size * 4 - 1), radius=size * 4 * 0.18, fill=255)
    icon.putalpha(mask.resize((size, size), Image.LANCZOS))
    return icon


def main():
    write("docs/app-icon.svg", svg())
    full = render(1024).convert("RGB")
    for catalog in ("iosApp/Assets.xcassets", "watchApp/Assets.xcassets"):
        save_png(full, f"{catalog}/AppIcon.appiconset/AppIcon-1024.png")
    save_png(render(512).convert("RGB"), "docs/play-icon.png")

    for app in ("androidApp", "wearApp"):
        res = f"{app}/src/main/res"
        stale = os.path.join(ROOT, res, "drawable-v24")
        if os.path.exists(os.path.join(stale, "ic_launcher_foreground.xml")):
            os.remove(os.path.join(stale, "ic_launcher_foreground.xml"))
            if not os.listdir(stale):
                os.rmdir(stale)
        write(f"{res}/drawable/ic_launcher_background.xml", android_background())
        write(f"{res}/drawable/ic_launcher_foreground.xml", android_foreground())
        write(f"{res}/drawable/ic_launcher_monochrome.xml", android_monochrome())
        write(f"{res}/mipmap-anydpi-v26/ic_launcher.xml", ADAPTIVE)
        write(f"{res}/mipmap-anydpi-v26/ic_launcher_round.xml", ADAPTIVE)
        for density, px in DENSITIES.items():
            source = render(px * 4)
            save_png(masked(source, px, round_icon=False), f"{res}/mipmap-{density}/ic_launcher.png")
            save_png(masked(source, px, round_icon=True), f"{res}/mipmap-{density}/ic_launcher_round.png")


if __name__ == "__main__":
    main()

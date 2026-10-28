#!/usr/bin/env python3
"""Writes the app's adaptive icon from shell-rs's logo, assets/logo/shellrs.svg:

  app/src/main/res/values/ic_launcher.xml                the tile's color, the background
  app/src/main/res/drawable/ic_launcher_foreground.xml   the mark
  app/src/main/res/drawable/ic_launcher_monochrome.xml   the mark in one color, for themed icons

  SHELLRS_DIR  the shell-rs checkout, ../shell-rs unless set

The mark is the logo's three shapes as they are drawn there (the prompt, the
cursor and the letters), centred on the 108dp layer and reaching 30dp from
its centre: inside the 66dp circle every launcher's mask keeps, with room to
spare in a round one. Run it again when the logo changes.
"""
import math
import os
import re
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
SHELLRS = os.path.abspath(os.environ.get("SHELLRS_DIR", os.path.join(ROOT, "..", "shell-rs")))
SVG = "{http://www.w3.org/2000/svg}"

LAYER = 108
# How far from the centre the mark reaches, in dp.
REACH = 30


def number(value, places=4):
    return f"{value:.{places}f}".rstrip("0").rstrip(".")


def main():
    logo = ET.parse(os.path.join(SHELLRS, "assets", "logo", "shellrs.svg")).getroot()
    shapes = {element.get("id"): element for element in logo.iter() if element.get("id")}
    tile = next(logo.iter(SVG + "rect"))
    prompt, cursor, letters = shapes["terminal"], shapes["cursor"], shapes["letters"]

    # The prompt: a stroke with round caps and joins, its ink as far as half its width from its points.
    prompt_points = [tuple(map(float, pair)) for pair in re.findall(r"([\d.]+)[ ,]([\d.]+)", prompt.get("d"))]
    half_stroke = float(prompt.get("stroke-width")) / 2
    # The cursor: a rect as round at its ends as it is wide, a pill.
    x, y, width, height = (float(cursor.get(name)) for name in ("x", "y", "width", "height"))
    radius = float(cursor.get("rx"))
    assert radius * 2 == width, "the cursor is no longer a pill"
    cursor_path = (f"M{number(x)},{number(y + radius)} A{number(radius)},{number(radius)} 0 0 1 "
                   f"{number(x + width)},{number(y + radius)} L{number(x + width)},{number(y + height - radius)} "
                   f"A{number(radius)},{number(radius)} 0 0 1 {number(x)},{number(y + height - radius)} Z")
    caps = [(x + radius, y + radius), (x + radius, y + height - radius)]
    # The letters: straight lines only.
    letters_d = letters.get("d")
    assert set(re.findall(r"[A-Za-z]", letters_d)) <= {"M", "L", "Z"}, "the letters have curves now"
    letter_points = [tuple(map(float, pair)) for pair in re.findall(r"([\d.]+)[ ,]([\d.]+)", letters_d)]

    # What is inked, as discs: each centred where the shape is, as large as it reaches past it.
    ink = ([(point, half_stroke) for point in prompt_points] + [(cap, radius) for cap in caps]
           + [(point, 0) for point in letter_points])
    left = min(px - r for (px, _), r in ink)
    right = max(px + r for (px, _), r in ink)
    top = min(py - r for (_, py), r in ink)
    bottom = max(py + r for (_, py), r in ink)
    centre = ((left + right) / 2, (top + bottom) / 2)
    reach = max(math.dist(centre, point) + r for point, r in ink)
    scale = REACH / reach
    translate = (LAYER / 2 - centre[0] * scale, LAYER / 2 - centre[1] * scale)

    def layer(comment, light, cursor_color, letter_color):
        return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- {comment} Written by scripts/app_icon.py from shell-rs's assets/logo/shellrs.svg: not edited by hand. -->
<!-- The letters' path is long, but the launcher draws an icon once for its size and keeps it -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools"
    tools:ignore="VectorPath"
    android:width="{LAYER}dp"
    android:height="{LAYER}dp"
    android:viewportWidth="{LAYER}"
    android:viewportHeight="{LAYER}">
    <group
        android:scaleX="{number(scale, 6)}"
        android:scaleY="{number(scale, 6)}"
        android:translateX="{number(translate[0])}"
        android:translateY="{number(translate[1])}">
        <path
            android:pathData="{prompt.get("d")}"
            android:strokeColor="{light}"
            android:strokeWidth="{number(half_stroke * 2)}"
            android:strokeLineCap="round"
            android:strokeLineJoin="round" />
        <path
            android:fillColor="{cursor_color}"
            android:pathData="{cursor_path}" />
        <path
            android:fillColor="{letter_color}"
            android:fillType="evenOdd"
            android:pathData="{letters_d}" />
    </group>
</vector>
'''

    light, accent = prompt.get("stroke").upper(), cursor.get("fill").upper()
    with open(os.path.join(RES, "drawable", "ic_launcher_foreground.xml"), "w") as file:
        file.write(layer("The icon's mark, on the tile's color.", light, accent, letters.get("fill").upper()))
    with open(os.path.join(RES, "drawable", "ic_launcher_monochrome.xml"), "w") as file:
        file.write(layer("The mark in one color, which a themed icon tints.", "#FFFFFF", "#FFFFFF", "#FFFFFF"))
    with open(os.path.join(RES, "values", "ic_launcher.xml"), "w") as file:
        file.write(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Written by scripts/app_icon.py from shell-rs's assets/logo/shellrs.svg: the tile's color. -->
<resources>
    <color name="ic_launcher_background">{tile.get("fill").upper()}</color>
</resources>
''')
    print(f"mark {number(right - left)} x {number(bottom - top)} at {number(scale)}: "
          f"{number((right - left) * scale)} x {number((bottom - top) * scale)} dp")


main()

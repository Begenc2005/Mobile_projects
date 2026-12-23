#!/usr/bin/env python3
"""Draws the logo: two soft octagons, two people. Where they come close, there is light."""
import math
import pathlib

res = pathlib.Path(__file__).parent.parent / "app/src/main/res"


def octagon(cx, cy, radius, cut=0.34):
    points = [
        (cx + radius * math.cos(math.radians(22.5 + 45 * i)), cy + radius * math.sin(math.radians(22.5 + 45 * i)))
        for i in range(8)
    ]
    path = ""
    for i in range(8):
        before, corner, after = points[i - 1], points[i], points[(i + 1) % 8]
        start = [corner[k] + (before[k] - corner[k]) * cut for k in (0, 1)]
        end = [corner[k] + (after[k] - corner[k]) * cut for k in (0, 1)]
        path += f"{'L' if i else 'M'}{start[0]:.2f},{start[1]:.2f}Q{corner[0]:.2f},{corner[1]:.2f} {end[0]:.2f},{end[1]:.2f}"
    return path + "Z"


HEAD = '<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"\n'


def gradient(attribute, start, end, *colors):
    items = "".join(f'<item android:offset="{o}" android:color="{c}" />' for o, c in colors)
    return (
        f'<aapt:attr name="android:{attribute}"><gradient android:type="linear" android:startX="{start[0]}" '
        f'android:startY="{start[1]}" android:endX="{end[0]}" android:endY="{end[1]}">{items}</gradient></aapt:attr>'
    )


left, right = octagon(44.5, 54, 20.5), octagon(63.5, 54, 20.5)
(res / "drawable/ic_launcher_foreground.xml").write_text(
    HEAD + 'android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    f'<path android:pathData="{left}">{gradient("fillColor", (26, 36), (62, 72), (0, "#FF8FD0F5"), (1, "#FF3E84B8"))}</path>\n'
    f'<path android:pathData="{right}" android:fillAlpha="0.92">{gradient("fillColor", (46, 36), (84, 72), (0, "#FFD9EEFB"), (1, "#FF7DB9E2"))}</path>\n'
    f'<group><clip-path android:pathData="{left}" />'
    f'<path android:pathData="{right}">{gradient("fillColor", (47, 38), (61, 70), (0, "#FFFFD98A"), (1, "#FFFF9438"))}</path></group>\n'
    "</vector>\n"
)
(res / "drawable/ic_launcher_background.xml").write_text(
    HEAD + 'android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    f'<path android:pathData="M0,0h108v108h-108z">{gradient("fillColor", (20, 0), (88, 108), (0, "#FF1D4A6B"), (1, "#FF091722"))}</path>\n'
    "</vector>\n"
)


def flat(name, size, a, b, stroke):
    (res / f"drawable/{name}.xml").write_text(
        HEAD + f'android:width="{size}dp" android:height="{size}dp" android:viewportWidth="{size}" android:viewportHeight="{size}">\n'
        f'<path android:pathData="{a}" android:strokeColor="#FFFFFF" android:strokeWidth="{stroke}" />\n'
        f'<path android:pathData="{b}" android:strokeColor="#FFFFFF" android:strokeWidth="{stroke}" />\n'
        f'<group><clip-path android:pathData="{a}" /><path android:pathData="{b}" android:fillColor="#FFFFFF" /></group>\n'
        "</vector>\n"
    )


flat("ic_launcher_monochrome", 108, octagon(45, 54, 19.5), octagon(63, 54, 19.5), 3.2)
flat("ic_mark", 24, octagon(8.6, 12, 7.2), octagon(15.4, 12, 7.2), 1.7)
(res / "mipmap-anydpi/ic_launcher.xml").write_text(
    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
    '    <background android:drawable="@drawable/ic_launcher_background" />\n'
    '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
    '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n'
)

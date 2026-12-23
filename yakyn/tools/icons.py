#!/usr/bin/env python3
"""Turns Phosphor SVGs into vector drawables: icons.py <@phosphor-icons/core>/assets app/src/main/res/drawable"""
import pathlib
import re
import sys

BOTH = """broadcast camera chats-teardrop check-circle microphone phone push-pin speaker-high user-circle video-camera
video-camera-slash""".split()
FILLED = """crown-simple microphone-slash paper-plane-tilt pause phone-disconnect play""".split()
REGULAR = """arrow-bend-up-left arrow-bend-up-right arrow-down battery-charging bell bell-slash bluetooth briefcase
camera-rotate caret-down caret-left caret-right chat-teardrop-dots check checks clock copy download-simple
envelope-simple eye eye-slash file file-pdf file-text file-zip film-strip hand-waving hard-drives headphones
image info keyboard link lock-key magnifying-glass map-pin music-notes note-pencil palette pencil-simple
phone-incoming phone-outgoing phone-x plugs-connected plus prohibit push-pin-slash share-network
shield-check sign-out smiley text-aa trash user user-minus user-plus users-three warning-circle wifi-high
wifi-slash x""".split()

source, target = map(pathlib.Path, sys.argv[1:])


def convert(style, name):
    file = f"{name}-fill" if style == "fill" else name
    svg = (source / style / f"{file}.svg").read_text()
    paths = re.findall(r'<path d="([^"]+)"', svg)
    assert paths and "<circle" not in svg and "<line" not in svg, name
    body = "\n".join(f'    <path android:fillColor="#000" android:pathData="{path}" />' for path in paths)
    (target / f"ph_{file.replace('-', '_')}.xml").write_text(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"\n'
        f'    android:viewportWidth="256" android:viewportHeight="256">\n{body}\n</vector>\n'
    )


for name in BOTH + REGULAR:
    convert("regular", name)
for name in BOTH + FILLED:
    convert("fill", name)

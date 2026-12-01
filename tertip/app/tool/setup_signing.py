#!/usr/bin/env python3
"""Adds a release signingConfig that uses android/app/tertip.jks (CI only)."""
import pathlib
import sys

pw = sys.argv[1]
g = pathlib.Path(__file__).resolve().parent.parent / "android/app/build.gradle.kts"
t = g.read_text()
cfg = f'''
    signingConfigs {{
        create("tertip") {{
            storeFile = file("tertip.jks")
            storePassword = "{pw}"
            keyAlias = "tertip"
            keyPassword = "{pw}"
        }}
    }}
'''
if 'create("tertip")' not in t:
    t = t.replace("    buildTypes {", cfg + "\n    buildTypes {", 1)
    t = t.replace('signingConfig = signingConfigs.getByName("debug")',
                  'signingConfig = signingConfigs.getByName("tertip")')
g.write_text(t)
print("signing: ok")

#!/usr/bin/env python3
"""check_standins.py <repository root>: fail unless every `flatsi` module of repo/kosabi/kosabi-modes.flat.properties has a
stand-in list in <root>/kosabi-standins/ (written by make_headers.sh from repo/kosabi/standins/) and every file a list
names exists. A `flatsi` module without its list does not build the measured configuration."""
import os, sys
root = sys.argv[1]
here = os.path.dirname(os.path.abspath(__file__))
modes_file = sys.argv[2] if len(sys.argv) > 2 else os.path.join(here, "kosabi-modes.flat.properties")
bad = []
n = 0
for line in open(modes_file):
    line = line.strip()
    if not line or line.startswith("#") or "=" not in line:
        continue
    key, mode = line.split("=", 1)
    if mode != "flatsi":
        continue
    n += 1
    name = key.replace("\\:", "_").replace(":", "_")
    f = os.path.join(root, "kosabi-standins", name + ".txt")
    if not os.path.isfile(f):
        bad.append(f"{key.replace(chr(92), '')}: no stand-in list {f}")
        continue
    missing = [p for p in open(f).read().split() if not os.path.exists(p)]
    if missing:
        bad.append(f"{key.replace(chr(92), '')}: {len(missing)} listed files missing, e.g. {missing[0]}")
for b in bad:
    print("check_standins: " + b)
print(f"check_standins: {n} flatsi modules, {len(bad)} problems")
sys.exit(1 if bad else 0)

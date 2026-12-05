#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""gate.py <repository root> <stock build log> <reference hashes.json> <new hashes.json>: puts back
(git checkout) every changed source file that a compile error names or whose classes differ from the
reference build, and appends them to explicit-reverted.txt. The configuration keys generator, whose
output changes on purpose, is left out of the comparison."""
import json
import re
import struct
import subprocess
import sys
from pathlib import Path


def source_file(data):
    """The SourceFile attribute of a class file."""
    n = struct.unpack(">H", data[8:10])[0]
    cp, i, pos = [None] * n, 1, 10
    while i < n:
        tag = data[pos]
        if tag == 1:
            ln = struct.unpack(">H", data[pos + 1:pos + 3])[0]
            cp[i] = data[pos + 3:pos + 3 + ln].decode("utf-8", "replace")
            pos += 3 + ln
        elif tag in (7, 8, 16, 19, 20):
            pos += 3
        elif tag == 15:
            pos += 4
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            pos += 5
        elif tag in (5, 6):
            pos += 9
            i += 1
        else:
            raise ValueError(tag)
        i += 1
    pos += 6
    pos += 2 + 2 * struct.unpack(">H", data[pos:pos + 2])[0]
    for _ in range(2):
        cnt = struct.unpack(">H", data[pos:pos + 2])[0]
        pos += 2
        for _ in range(cnt):
            pos += 6
            ac = struct.unpack(">H", data[pos:pos + 2])[0]
            pos += 2
            for _ in range(ac):
                pos += 6 + struct.unpack(">I", data[pos + 2:pos + 6])[0]
    ac = struct.unpack(">H", data[pos:pos + 2])[0]
    pos += 2
    for _ in range(ac):
        ni, al = struct.unpack(">HI", data[pos:pos + 6])
        if cp[ni] == "SourceFile":
            return cp[struct.unpack(">H", data[pos + 6:pos + 8])[0]]
        pos += 6 + al
    return None


root, log, ref, new = Path(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4]
changed = set(subprocess.run(["git", "-C", str(root), "diff", "--name-only"], capture_output=True, text=True).stdout.split())
out = set()
for line in open(log, errors="replace"):
    m = re.match(r"^e: file://" + re.escape(str(root)) + r"/([^:]+\.kt):", line)
    if m and m.group(1) in changed:
        out.add(m.group(1))
def hashes(path):
    """class path -> hash, from ../realbuild/class_hashes.py's {module: {class path: hash}}."""
    d = json.load(open(path))
    return {m + "/" + c: h for m, cs in d.items() for c, h in cs.items()} if d and isinstance(next(iter(d.values())), dict) else d


a, b = hashes(ref), hashes(new)
differing = 0
for k, h in a.items():
    if k not in b or b[k] == h or "configuration-keys-generator/" in k:
        continue
    differing += 1
    mdir = k.split("/build/classes/")[0]
    sf = source_file((root / k).read_bytes())
    out |= {f for f in changed if f.startswith(mdir + "/") and f.endswith("/" + str(sf))}
for f in sorted(out):
    subprocess.run(["git", "-C", str(root), "checkout", "--", f])
with open("explicit-reverted.txt", "a") as fh:
    fh.writelines(str(root / f) + "\n" for f in sorted(out))
print(f"differing classes {differing}, reverted files {len(out)}")

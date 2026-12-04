#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""class_hashes.py <generated-build-dir> <out.json>: SHA-256 of every compiled class file (Kotlin and
Java outputs) per module of a generated build."""
import hashlib
import json
import sys
from pathlib import Path

root, out = Path(sys.argv[1]), Path(sys.argv[2])
dirs = {}
for line in (root / "settings.gradle.kts").read_text().splitlines():
    if line.startswith('project("') and ".projectDir = file(" in line:
        p = line.split('"')[1]
        dirs[p] = line.split('file("')[1].split('"')[0]
res = {}
for m in [l.strip() for l in (root / "members.txt").read_text().splitlines() if l.strip()]:
    files = {}
    for kind in ("kotlin", "java"):
        base = root / dirs[m] / "build/classes" / kind / "main"
        if base.exists():
            for f in sorted(base.rglob("*")):
                if f.is_file():
                    files[f"{kind}/{f.relative_to(base)}"] = hashlib.sha256(f.read_bytes()).hexdigest()
    res[m] = files
out.write_text(json.dumps(res, indent=0, sort_keys=True))
print("modules", sum(1 for v in res.values() if v), "class files", sum(len(v) for v in res.values()))

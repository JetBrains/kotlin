#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""class_hashes.py <repository root> <out.json>: SHA-256 of every class file under a module's
build/classes/{kotlin,java}/main, as {module directory: {class path: hash}} (the format of
../bench/compare_hashes.py; repo/ and .gradle/ left out)."""
import hashlib
import json
import os
import sys

root, out = sys.argv[1], sys.argv[2]
hashes = {}
for d, dirs, files in os.walk(root):
    rel = os.path.relpath(d, root)
    if rel.split(os.sep)[0] in ("repo", ".gradle", ".git"):
        dirs[:] = []
        continue
    if "/build/classes/kotlin/main" in "/" + rel or "/build/classes/java/main" in "/" + rel:
        for f in files:
            if f.endswith(".class"):
                p = os.path.join(d, f)
                rp = os.path.relpath(p, root)
                module, _, cls = rp.partition("/build/classes/")
                with open(p, "rb") as fh:
                    hashes.setdefault(module, {})["build/classes/" + cls] = hashlib.sha256(fh.read()).hexdigest()
with open(out, "w") as fh:
    json.dump(hashes, fh, sort_keys=True)
print(f"{sum(len(v) for v in hashes.values())} class files")

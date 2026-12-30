#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""compare_hashes.py <a.json> <b.json>: compare two class_hashes.py outputs file by file.
Exit code 0 only if both sides have the same files with the same bytes."""
import collections
import json
import sys

a, b = (json.load(open(f)) for f in sys.argv[1:3])


def flat(h):
    return {m + "/" + f: v for m, files in h.items() for f, v in files.items()}


fa, fb = flat(a), flat(b)
diff = sorted(k for k in fa.keys() & fb.keys() if fa[k] != fb[k])
only = sorted(fa.keys() ^ fb.keys())
same = len(fa.keys() & fb.keys()) - len(diff)
print(f"class files {len(fa)} vs {len(fb)}; identical {same}; differ {len(diff)}; one side only {len(only)}")
if diff or only:
    print(collections.Counter(k.split("/")[0] for k in diff + only).most_common(10))
    for k in (diff + only)[:20]:
        print("  ", k)
sys.exit(0 if not diff and not only else 1)

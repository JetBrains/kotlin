#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""abi_report.py <generated-build-dir> <gradle-log>: CompareABI verdict per module after
`kosabiAbi kosabiCompareAbi -Pkosabi.classAbi=true` (see compare_abi.sh). Prints one line per module and
a summary; exit code 0 only if every module with a Kosabi ABI reports MATCH."""
import collections
import re
import sys
from pathlib import Path

root, log = Path(sys.argv[1]), Path(sys.argv[2]).read_text(errors="replace")
dirs = {}
for line in (root / "settings.gradle.kts").read_text().splitlines():
    if line.startswith('project("') and ".projectDir = file(" in line:
        dirs[line.split('"')[1]] = line.split('file("')[1].split('"')[0]
failed = {}
for b in re.split(r"\n\* What went wrong:\n", log)[1:]:
    m = re.match(r"Execution failed for task '([^']+):(\w+)'", b)
    if m:
        failed.setdefault(m.group(1), m.group(2))
verdicts = collections.Counter()
for p in [l.strip() for l in (root / "members.txt").read_text().splitlines() if l.strip()]:
    c = root / dirs[p] / "build/kosabi/compare.txt"
    if p in failed:
        v = f"FAILED({failed[p]})"
    elif c.exists():
        v = c.read_text().split("\n", 1)[0].split()[0].replace("verdict=", "") if c.read_text().strip() else "EMPTY"
    else:
        v = "no-abi"
    verdicts[v] += 1
    print(f"{p:50} {v}")
print("summary:", dict(verdicts))
bad = sum(n for v, n in verdicts.items() if v not in ("MATCH", "no-abi"))
sys.exit(0 if bad == 0 and verdicts["MATCH"] > 0 else 1)

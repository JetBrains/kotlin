#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""explicit_types.py <projects.tsv> <modes file> <tool classpath> [--apply]: one round of explicit types.

For every `flat` module of the modes file, reads the warnings of its last draft ABI run
(build/kosabi/work/abigen.log, kosabi.draft=true) that say a declaration's inferred type became
`error/NonExistentClass`. TypeDump reads the declared Kotlin type of each such member from the module's
stock classes (build/classes/kotlin/main). The source file is the git-tracked file of the module with the
class's SourceFile name and package. Types are written short when the file can already resolve the
short name (an explicit import of that class, the file's package, or a default import), otherwise fully
qualified, so no import is added and no line moves. With --apply, ExplicitTypes writes `: <type>` after
the property name or the parameter list. Files listed in explicit-reverted.txt in the working directory (absolute, or
relative to the repository root) are skipped. Writes explicit-edits.tsv and explicit-apply.tsv in the working directory."""
import collections
import os
import re
import subprocess
import sys
from pathlib import Path

PROJECTS, MODES, TOOL_CP = sys.argv[1], sys.argv[2], sys.argv[3]
APPLY = "--apply" in sys.argv
JAVA = os.path.join(os.environ["JAVA_HOME"], "bin", "java") if os.environ.get("JAVA_HOME") else "java"
DIRS = dict(l.rstrip("\n").split("\t") for l in open(PROJECTS))
ROOT = Path(DIRS[":"])
MODULES = [":" + l.split("=")[0].replace("\\:", ":") for l in open(MODES) if l.strip().endswith("=flat")]
ERR = re.compile(r"kosabi ABI validation: `([\w.$]+)` emits `(field|method) `([^`(]+)(\([^`]*)?`")
DEFAULT = {"kotlin", "kotlin.annotation", "kotlin.collections", "kotlin.comparisons", "kotlin.io",
           "kotlin.ranges", "kotlin.sequences", "kotlin.text", "kotlin.jvm", "java.lang"}
IMP = re.compile(r"^\s*import\s+([\w.`]+)(\s+as\s+(\w+))?", re.M)
PKG = re.compile(r"^\s*package\s+([\w.`]+)", re.M)
TOK = re.compile(r"(?<![\w.])[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)+")


def binary(mdir, dotted):
    """org.a.B.C (the validator prints '.' for nesting too) -> the class file name that exists."""
    root = mdir / "build/classes/kotlin/main"
    parts = dotted.split(".")
    for i in range(len(parts), 0, -1):
        cand = "/".join(parts[:i]) + ("$" + "$".join(parts[i:]) if i < len(parts) else "")
        if (root / (cand + ".class")).exists():
            return cand
    return dotted.replace(".", "/")


def requests(mdir):
    log = mdir / "build/kosabi/work/abigen.log"
    out = set()
    if not log.exists():
        return []
    for line in log.read_text(errors="replace").splitlines():
        if "error/NonExistentClass" not in line or "kosabi ABI validation" not in line or "method instruction" in line:
            continue
        m = ERR.search(line)
        if not m:
            continue
        cls, kind, name, desc = m.group(1), m.group(2), m.group(3), (m.group(4) or "").split(" ")[0]
        if kind == "method" and (name.startswith("<") or name.endswith("$default")):
            continue
        out.add((binary(mdir, cls), kind, name, desc))
    return sorted(out)


_files = {}


def tracked(mdir):
    if mdir not in _files:
        rel = str(mdir.relative_to(ROOT))
        ls = subprocess.run(["git", "-C", str(ROOT), "ls-files", "--", rel], capture_output=True, text=True).stdout.split()
        d = collections.defaultdict(list)
        for f in ls:
            if f.endswith(".kt") and "/test" not in f[len(rel):] and "/build/" not in f:
                d[Path(f).name].append(ROOT / f)
        _files[mdir] = d
    return _files[mdir]


def pkg_of(f):
    m = PKG.search(f.read_text(errors="replace")[:4000])
    return m.group(1).replace("`", "") if m else ""


_info = {}


def short(path, typ):
    if path not in _info:
        t = Path(path).read_text(errors="replace")
        explicit, simple, star = set(), {}, False
        for im in IMP.finditer(t):
            name = im.group(1).replace("`", "")
            if name.endswith(".*"):
                star = True
            elif im.group(3):
                simple.setdefault(im.group(3), set()).add(None)
            else:
                explicit.add(name)
                simple.setdefault(name.rsplit(".", 1)[-1], set()).add(name)
        _info[path] = (pkg_of(Path(path)), explicit, simple, star)
    pkg, explicit, simple, star = _info[path]

    def rep(m):
        tok = m.group(0)
        seg = tok.split(".")
        i = 0
        while i < len(seg) and seg[i][:1].islower():
            i += 1
        if i == 0 or i == len(seg):
            return tok
        tpkg, cls = ".".join(seg[:i]), seg[i:]
        first = tpkg + "." + cls[0]
        taken = simple.get(cls[0], set())
        if first in explicit and taken == {first}:
            return ".".join(cls)
        if taken:
            return tok
        if tpkg == pkg or (tpkg in DEFAULT and not star):
            return ".".join(cls)
        return tok

    return TOK.sub(rep, typ)


def main():
    rows, edits = [], []
    for p in MODULES:
        mdir = Path(DIRS[p])
        reqs = requests(mdir)
        if not reqs:
            continue
        tsv = mdir / "build/kosabi/typedump-req.tsv"
        tsv.write_text("".join("\t".join(r) + "\n" for r in reqs))
        td = subprocess.run([JAVA, "-cp", TOOL_CP, "TypeDump", str(mdir / "build/classes/kotlin/main"), str(tsv)],
                            capture_output=True, text=True)
        if td.returncode:
            sys.exit(f"TypeDump failed for {p}:\n{td.stderr[-2000:]}")
        out = td.stdout
        seen = set()
        for line in out.splitlines():
            c = line.split("\t")
            if len(c) < 10:
                continue
            cls, kind, name, desc, status, source, decl, kname, params, typ = c[:10]
            where = c[10] if len(c) > 10 else cls
            owner = c[11] if len(c) > 11 else "C"
            rows.append(status)
            if status != "OK":
                continue
            pkg, simple = (where.rsplit("/", 1) if "/" in where else ("", where))
            container = "" if owner == "F" else simple
            hits = [f for f in tracked(mdir).get(source, []) if pkg_of(f) == pkg.replace("/", ".")]
            if len(hits) != 1:
                continue
            key = (str(hits[0]), container, decl, kname, params if decl == "function" else "-1")
            if key not in seen:
                seen.add(key)
                edits.append("\t".join(list(key) + [short(str(hits[0]), typ)]))
    rev = Path("explicit-reverted.txt")
    skip = {x if x.startswith("/") else str(ROOT / x) for x in rev.read_text().split()} if rev.exists() else set()
    edits = [e for e in edits if e.split("\t")[0] not in skip]
    Path("explicit-edits.tsv").write_text("".join(e + "\n" for e in edits))
    print("requests", len(rows), dict(collections.Counter(rows)), "edits", len(edits))
    if APPLY and edits:
        r = subprocess.run([JAVA, "-Xmx8g", "-cp", TOOL_CP, "ExplicitTypesKt", "explicit-edits.tsv"], capture_output=True, text=True)
        Path("explicit-apply.tsv").write_text(r.stdout)
        print("applied", dict(collections.Counter(l.split("\t")[0] for l in r.stdout.splitlines() if l)))


main()

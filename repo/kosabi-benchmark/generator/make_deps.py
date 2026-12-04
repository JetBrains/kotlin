#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""Prepare the external dependencies of the generated build that Maven Central does not carry.

Writes <out>/m2 (a local Maven repository) and <out>/kotlin-compiler-2.4.21.jar.

- IntelliJ platform 251 classes come from the Android Studio 2025.1.2.13 Linux distribution
  (IntelliJ 251.26094.121; the repository's build uses 251.27812.49, a later build of the same 2025.1
  branch). Every IntelliJ coordinate the modules use (util-base, core, java-psi, jps-model, analysis,
  asm-all, fastutil, jdom, ...) resolves to one merged jar (generated.local:ij-merged) through its POM,
  so every module compiles against the same superset. Not merged: kotlin/, kotlinx/,
  org/jetbrains/kotlin/ and org/jetbrains/annotations/ classes that annotations 13.0 has (the build
  takes those from Maven Central), and jar signatures.
- org.jetbrains.kotlin:protobuf-lite:2.6.1-2: org/jetbrains/kotlin/protobuf/** of the published
  kotlin-compiler 2.4.21 jar.
- org.jetbrains.intellij.deps:log4j:1.2.17.2: log4j:log4j:1.2.17 from Maven Central.
- generated.local:tools-jar-api:1.8: lib/tools.jar of a JDK 8.

Usage: make_deps.py --android-studio <android-studio-2025.1.2.13-linux.tar.gz or extracted dir> --jdk8 <JDK 8 home>
"""
import argparse
import re
import shutil
import tarfile
import urllib.request
import zipfile
from pathlib import Path

KIT = Path(__file__).resolve().parent.parent
IJ = "251.27812.49"
EXCL = re.compile(r"^(kotlin/|kotlinx/|org/jetbrains/kotlin/|META-INF/.*\.(SF|RSA|DSA|EC)$|META-INF/MANIFEST\.MF$|module-info\.class$|META-INF/versions/)")
AS_JARS = ["lib/util-8.jar", "lib/util.jar", "lib/util_rt.jar", "lib/app.jar", "lib/lib.jar", "lib/jps-model.jar",
           "lib/trove.jar", "plugins/java/lib/java-frontback.jar", "plugins/java/lib/java-impl.jar"]


def pom(g, a, v, deps=()):
    d = "".join(f"<dependency><groupId>{dg}</groupId><artifactId>{da}</artifactId><version>{dv}</version></dependency>"
                for dg, da, dv in deps)
    return ('<?xml version="1.0" encoding="UTF-8"?>\n<project xmlns="http://maven.apache.org/POM/4.0.0">'
            f"<modelVersion>4.0.0</modelVersion><groupId>{g}</groupId><artifactId>{a}</artifactId><version>{v}</version>"
            f"<dependencies>{d}</dependencies></project>\n")


class M2:
    def __init__(self, root: Path):
        self.root = root

    def put(self, g, a, v, jar: Path = None, deps=()):
        d = self.root / g.replace(".", "/") / a / v
        d.mkdir(parents=True, exist_ok=True)
        (d / f"{a}-{v}.pom").write_text(pom(g, a, v, deps))
        j = d / f"{a}-{v}.jar"
        if jar is not None:
            shutil.copyfile(jar, j)
        else:
            with zipfile.ZipFile(j, "w") as z:
                z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n")


def download(maven: str, coord: str, dest: Path) -> Path:
    g, a, v = coord.split(":")
    if not dest.exists():
        url = f"{maven.rstrip('/')}/{g.replace('.', '/')}/{a}/{v}/{a}-{v}.jar"
        print("download", url, flush=True)
        with urllib.request.urlopen(url, timeout=600) as r, open(dest.with_suffix(".part"), "wb") as f:
            shutil.copyfileobj(r, f)
        dest.with_suffix(".part").rename(dest)
    return dest


def android_studio_dir(arg: Path, work: Path) -> Path:
    if arg.is_dir():
        return arg if (arg / "lib").is_dir() else arg / "android-studio"
    out = work / "android-studio-extract"
    if not (out / "android-studio/lib").is_dir():
        print("extract", arg, flush=True)
        with tarfile.open(arg) as t:
            members = [m for m in t.getmembers()
                       if m.name.startswith(("android-studio/lib/", "android-studio/plugins/java/lib/"))]
            t.extractall(out, members=members, filter="data")
    return out / "android-studio"


def merged_ij(as_dir: Path, a13: Path, a26: Path, out: Path) -> int:
    seen = set(zipfile.ZipFile(a13).namelist())  # annotations 13.0 stays the build's
    have = set(seen)
    n = 0
    out.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zo:
        for rel in AS_JARS:
            with zipfile.ZipFile(as_dir / rel) as zi:
                for e in zi.infolist():
                    nm = e.filename
                    if nm.endswith("/") or EXCL.match(nm) or nm in seen:
                        continue
                    seen.add(nm); zo.writestr(nm, zi.read(nm)); n += 1
        # IntelliJ's org.jetbrains.annotations classes that annotations 13.0 lacks (SystemIndependent, ...)
        for aj in (as_dir / "lib/annotations.jar", a26):
            with zipfile.ZipFile(aj) as zi:
                for nm in zi.namelist():
                    if nm.startswith("org/jetbrains/annotations/") and nm.endswith(".class") and nm not in have and nm not in seen:
                        seen.add(nm); zo.writestr(nm, zi.read(nm)); n += 1
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--android-studio", type=Path, required=True)
    ap.add_argument("--jdk8", type=Path, required=True)
    ap.add_argument("--maven-url", default="https://repo.maven.apache.org/maven2")
    ap.add_argument("--out", type=Path, default=KIT / "build" / "deps")
    a = ap.parse_args()
    out = a.out.resolve()
    dl = out / "downloads"
    dl.mkdir(parents=True, exist_ok=True)
    compiler = download(a.maven_url, "org.jetbrains.kotlin:kotlin-compiler:2.4.21", out / "kotlin-compiler-2.4.21.jar")
    a13 = download(a.maven_url, "org.jetbrains:annotations:13.0", dl / "annotations-13.0.jar")
    a26 = download(a.maven_url, "org.jetbrains:annotations:26.0.2", dl / "annotations-26.0.2.jar")
    log4j = download(a.maven_url, "log4j:log4j:1.2.17", dl / "log4j-1.2.17.jar")
    m2 = M2(out / "m2")
    as_dir = android_studio_dir(a.android_studio, dl)
    ijm = m2.root / "generated/local/ij-merged" / IJ / f"ij-merged-{IJ}.jar"
    n = merged_ij(as_dir, a13, a26, ijm)
    (ijm.parent / f"ij-merged-{IJ}.pom").write_text(pom("generated.local", "ij-merged", IJ))
    print("ij-merged entries", n)
    ij = [("generated.local", "ij-merged", IJ)]
    for art in ("util-base", "util", "core", "core-impl", "extensions", "util-rt", "util-class-loader", "util-xml-dom",
                "util-jdom", "jps-model", "jps-model-impl", "diagnostic", "util-coroutines", "analysis"):
        m2.put("com.jetbrains.intellij.platform", art, IJ, deps=ij)
    for art in ("java-frontback-psi", "java-psi", "java-frontback-psi-impl", "java-psi-impl"):
        m2.put("com.jetbrains.intellij.java", art, IJ, deps=ij)
    m2.put("org.jetbrains.intellij.deps", "asm-all", "9.6.1", deps=ij)
    m2.put("org.jetbrains.intellij.deps.fastutil", "intellij-deps-fastutil", "8.5.14-jb1", deps=ij)
    m2.put("org.jetbrains.intellij.deps", "jdom", "2.0.6", deps=ij)
    m2.put("org.jetbrains.intellij.deps", "log4j", "1.2.17.2", log4j)
    pb = dl / "protobuf-lite-2.6.1-2.jar"
    with zipfile.ZipFile(compiler) as zi, zipfile.ZipFile(pb, "w", zipfile.ZIP_DEFLATED) as zo:
        for nm in zi.namelist():
            if nm.startswith("org/jetbrains/kotlin/protobuf/") and not nm.endswith("/"):
                zo.writestr(nm, zi.read(nm))
    m2.put("org.jetbrains.kotlin", "protobuf-lite", "2.6.1-2", pb)
    m2.put("generated.local", "intellij-core", IJ, deps=ij + [("org.jetbrains.intellij.deps", "asm-all", "9.6.1")])
    tools = a.jdk8 / "lib/tools.jar"
    if not tools.exists():
        raise SystemExit(f"no lib/tools.jar in {a.jdk8}: --jdk8 must be a JDK 8 home")
    m2.put("generated.local", "tools-jar-api", "1.8", tools)
    print("deps ready in", out)


if __name__ == "__main__":
    main()

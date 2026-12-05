#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""build-kosabi.py <compilerplugins dir> <compiler version> <inputs dir> <out dir>

Builds k2-jvm-abi-gen.jar and stubsgen_k2.jar of Kosabi for one Kotlin compiler version from the meta/buck2 sources
(prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins), without Buck: the sources are
compiled as one module by that compiler itself, against its kotlin-compiler-embeddable, with the compilercompat
bucket the BUCK files select. Each jar holds the compiled classes, the runtime libraries the plugins need and its
plugin's service files. Jar entries are sorted and carry a fixed timestamp.
<inputs dir> holds the jars of kosabi-inputs.txt (build-kosabi.sh downloads and verifies them).
"""
import glob
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

R, VER, INPUTS, OUT = os.path.abspath(sys.argv[1]), sys.argv[2], os.path.abspath(sys.argv[3]), os.path.abspath(sys.argv[4])
JAVA = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21")
PINNED = {}
for line in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "kosabi-inputs.txt")):
    if line.startswith("#") or not line.strip():
        continue
    g, n, v, _, _ = line.split()
    PINNED.setdefault((g, n), []).append(v)


def jar(group, name, version=None):
    """The pinned jar of group:name: the given version, else the only pinned version."""
    versions = PINNED.get((group, name), [])
    if version is None:
        if len(versions) != 1:
            raise SystemExit(f"not pinned exactly once: {group}:{name} {versions}")
        version = versions[0]
    if version not in versions:
        raise SystemExit(f"not pinned: {group}:{name}:{version}")
    return os.path.join(INPUTS, f"{name}-{version}.jar")


K = "org.jetbrains.kotlin"


def jar_or_newest(group, name, version):
    return jar(group, name, version if version in PINNED.get((group, name), []) else None)


compiler = jar(K, "kotlin-compiler-embeddable", VER)
stdlib = jar(K, "kotlin-stdlib", VER)
runtime = [
    compiler, stdlib,
    jar(K, "kotlin-script-runtime", VER), jar(K, "kotlin-reflect"),
    jar(K, "kotlin-daemon-embeddable", VER),
    jar("org.jetbrains.intellij.deps", "trove4j"),
    jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm"),
    jar("org.jetbrains", "annotations"),
]
libs = {
    "metadata": jar_or_newest(K, "kotlin-metadata-jvm", VER),
    "coroutines": jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm"),
    "poet": jar("com.squareup", "kotlinpoet-jvm"),
    "reflect": jar(K, "kotlin-reflect"),
}
compose = [jar(K, "kotlin-compose-compiler-plugin-embeddable", "2.5.0" if VER.startswith("2.5") else "2.4.21")]

# Sources: the modules the two java_binary rules depend on.
mods = ["common", "kosabi/common", "kosabi/common/stub", "kosabi/stubsgen", "kosabi/k2-jvm-abi-gen"]
pre24 = tuple(int(x) for x in VER.split("-")[0].split(".")[:2]) < (2, 4)
bucket = "2.5.20" if VER.startswith("2.5.20") else {"2.4.20": "2.4.21"}.get(VER, VER)
cc = os.path.join(R, "kosabi/k2-jvm-abi-gen/src/main/kotlin/compilercompat")
srcs = []
for m in mods:
    base = os.path.join(R, m)
    for dp, dn, fs in os.walk(base):
        rel = os.path.relpath(dp, R)
        if "/meta_only" in "/" + rel:
            continue
        if "/compilercompat/" in rel + "/" or rel.endswith("compilercompat"):
            continue
        if rel.startswith("kosabi/stubsgen/cli") or (m == "common" and rel != "common"):
            continue
        # nested module dirs are walked by their own entry
        if m in ("kosabi/common",) and rel != "kosabi/common":
            continue
        srcs += [os.path.join(dp, f) for f in fs if f.endswith((".kt", ".java"))]
if pre24:
    srcs += glob.glob(os.path.join(R, "common/compilercompat/2.2.0/*.kt"))
if bucket == "2.5.20":
    own = glob.glob(os.path.join(cc, "2.5.20/*.kt"))
    names = {os.path.basename(f) for f in own}
    shared = [os.path.join(cc, "2.4.21", n) for n in (
        "DependencyListCompat.kt ErrorTypeMetadataCompat.kt FirCollectionLiteralCompat.kt "
        "FirDefaultVisitorVoidCompat.kt FirNamedFunctionCopyCompat.kt FirProvidedDeclarationsCompat.kt "
        "FirResultCompat.kt FirSourceModuleDataCompat.kt FrontendPipelineCompat.kt "
        "InlineBodyCodegenCompat.kt IrAnnotationCompat.kt IrGenerationExtensionsCompat.kt "
        "IrNonAbiStripper.kt IrValueArgumentsCompat.kt IrVisitorCompat.kt JavaClassResolverCompat.kt "
        "MetadataVersionCompat.kt OptInAnnotationsCompat.kt PipelineCompat.kt ReturnValueStatusCompat.kt"
    ).split()]
    srcs += own + [f for f in shared + glob.glob(os.path.join(cc, "2.5.0/*.kt"))
                   if os.path.basename(f) not in names]
else:
    srcs += glob.glob(os.path.join(cc, bucket, "*.kt"))
srcs = sorted(set(srcs))

classes = tempfile.mkdtemp(prefix="kosabi-classes-")
cp = [compiler, stdlib, jar("org.jetbrains", "annotations")] + list(libs.values()) + compose
args = [os.path.join(JAVA, "bin/java"), "-Xmx8g", "-cp", ":".join(runtime), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-d", classes, "-cp", ":".join(cp), "-no-stdlib", "-no-reflect", "-jvm-target", "11",
        "-Xskip-prerelease-check", "-Xsuppress-version-warnings", "-nowarn",
        "-opt-in=kotlin.RequiresOptIn", "-opt-in=org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi",
        "-opt-in=org.jetbrains.kotlin.config.CompilerConfiguration.Internals",
        "-opt-in=org.jetbrains.kotlin.utils.addToStdlib.UnsafeCastFunction",
        "-opt-in=org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI",
        "-opt-in=org.jetbrains.kotlin.fir.symbols.SymbolInternals",
        "-opt-in=org.jetbrains.kotlin.DeprecatedForRemovalCompilerApi",
        "-opt-in=org.jetbrains.kotlin.psi.KtImplementationDetail",
        "-Xjdk-release=11"] + srcs
r = subprocess.run(args, capture_output=True, text=True)
errs = [l for l in (r.stdout + r.stderr).splitlines() if l.startswith("error:") or ": error:" in l or l.startswith("e: ")]
print(f"{VER}: {len(srcs)} files, kotlinc exit {r.returncode}, {len(errs)} errors")
if r.returncode != 0:
    print("\n".join(errs[:40]))
    sys.exit(1)
java = [s for s in srcs if s.endswith(".java")]
if java:
    r = subprocess.run([os.path.join(JAVA, "bin/javac"), "-nowarn", "--release", "11", "-d", classes,
                        "-cp", ":".join(cp + [classes])] + java, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout + r.stderr)
        sys.exit(1)

os.makedirs(OUT, exist_ok=True)


EPOCH = (1980, 1, 1, 0, 0, 0)


def put(z, name, data):
    info = zipfile.ZipInfo(name, EPOCH)
    info.compress_type = zipfile.ZIP_DEFLATED
    info.external_attr = 0o644 << 16
    z.writestr(info, data)


def pack(name, services_dir, extra):
    entries, services = {}, {}
    for dp, dn, fs in os.walk(classes):
        for f in fs:
            p = os.path.join(dp, f)
            entries[os.path.relpath(p, classes)] = open(p, "rb").read()
    for j in extra:
        with zipfile.ZipFile(j) as s:
            for e in s.infolist():
                n = e.filename
                if n.endswith("/") or n.upper().startswith("META-INF/") and (
                        n.upper().endswith((".SF", ".RSA", ".DSA")) or n.upper() == "META-INF/MANIFEST.MF"):
                    continue
                if n.startswith("META-INF/services/"):
                    services.setdefault(n, []).append(s.read(n).decode())
                    continue
                entries.setdefault(n, s.read(n))
    for f in sorted(os.listdir(services_dir)):
        services.setdefault("META-INF/services/" + f, []).append(open(os.path.join(services_dir, f)).read())
    for n, parts in services.items():
        entries[n] = ("\n".join(x.strip() for x in parts) + "\n").encode()
    with zipfile.ZipFile(os.path.join(OUT, name), "w") as z:
        for n in sorted(entries):
            put(z, n, entries[n])
    print(name, os.path.getsize(os.path.join(OUT, name)))


inference = []
if compose:
    tmp = tempfile.mkdtemp()
    inf = os.path.join(tmp, "inference.jar")
    with zipfile.ZipFile(compose[0]) as s, zipfile.ZipFile(inf, "w") as d:
        for e in sorted(s.infolist(), key=lambda e: e.filename):
            if e.filename.startswith("androidx/compose/compiler/plugins/kotlin/inference/") and not e.filename.endswith("/"):
                put(d, e.filename, s.read(e.filename))
    inference = [inf]
pack("k2-jvm-abi-gen.jar", os.path.join(R, "kosabi/k2-jvm-abi-gen/resources/META-INF/services"),
     [libs["metadata"], libs["coroutines"]] + inference)
pack("stubsgen_k2.jar", os.path.join(R, "kosabi/stubsgen/plugin/resources/META-INF/services"),
     [libs["metadata"], libs["poet"], libs["reflect"]])
shutil.rmtree(classes)

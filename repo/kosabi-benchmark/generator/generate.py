#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""Generate a standalone Gradle build of the Kotlin compiler modules from this repository.

The generated build is a measurement harness, not a replacement for the repository's own build.

Kept from the repository's build: the module boundaries and main sources (src/ and gen/), the project
dependencies with their configuration (api/implementation/compileOnly; `embedded` -> api), language
and API versions, the common compiler arguments of common-configuration.gradle.kts, the per-module
opt-ins and free arguments, -XXexplicit-return-types for require-explicit-types modules, JVM target 1.8.

Replaced: the build-logic plugins (repo/gradle-build-conventions), the bootstrap compiler (stock Kotlin
Gradle plugin 2.4.21 instead), the JDK toolchains (one JDK 21; Kotlin -jvm-target 1.8, javac
-source/-target 8; JDK 8 only for modules that compile against tools.jar). Tests and test fixtures
are not part of the generated build. A few external dependencies that only JetBrains' repositories
carry are replaced by equivalents (see make_deps.py).

Usage: generate.py --out DIR --deps DIR --jdk8 DIR [--repo DIR] [--roots FILE]
"""
import argparse
import json
import re
import shutil
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
KIT = HERE.parent
TEST_DIRS = {"test", "tests", "testFixtures", "testData", "jvmTest", "commonTest"}  # not compiled
CONF = r"(api|implementation|compileOnly|embedded|compileOnlyApi)"
KOTLIN_VERSION = "2.4.21"
IJ = "251.27812.49"

# Projects that the generated build takes from published artifacts instead of sources.
EXTERNAL = {
    ":kotlin-stdlib": None,  # the Kotlin Gradle plugin adds kotlin-stdlib 2.4.21
    ":kotlin-gradle-plugins-bom": None,  # a Gradle platform for the Gradle plugins, not compiler code
    # Built with shading/ProGuard or as a multiplatform library in the repository's build: the
    # published 2.4.21 artifacts stand in, as the stdlib does.
    ":kotlin-reflect": "org.jetbrains.kotlin:kotlin-reflect:2.4.21",
    ":kotlin-metadata-jvm": "org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21",
    ":kotlin-metadata": "org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21",
    ":kotlin-script-runtime": "org.jetbrains.kotlin:kotlin-script-runtime:2.4.21",
    # A shaded repackaging of :kotlin-scripting-dependencies-maven (not published): the project itself.
    ":kotlin-scripting-dependencies-maven-all": ":kotlin-scripting-dependencies-maven",
}

# External dependency helpers of the repository's build -> coordinates (versions from
# gradle/libs.versions.toml and gradle/versions.properties at 2.4.21). generated.local:intellij-core
# aggregates the jars of :dependencies:intellij-core (see make_deps.py).
LIBS = {
    "intellijCore()": [f"generated.local:intellij-core:{IJ}"],
    "libs.guava": ["com.google.guava:guava:33.3.1-jre"],
    "libs.intellij.fastutil": ["it.unimi.dsi:fastutil:8.5.14"],  # JetBrains' -jb1 build is not on Maven Central
    "libs.intellij.asm": ["org.jetbrains.intellij.deps:asm-all:9.6.1"],
    'commonDependency("org.jetbrains.kotlin:kotlin-reflect")': ["org.jetbrains.kotlin:kotlin-reflect:2.4.21"],
    "libs.kotlinx.coroutines.core.jvm": ["org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.8.0"],
    "libs.kotlinx.coroutines.core": ["org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.8.0"],
    'commonDependency("org.jetbrains.intellij.deps:jdom:2.0.6")': ["org.jetbrains.intellij.deps:jdom:2.0.6"],
    'commonDependency("javax.inject")': ["javax.inject:javax.inject:1"],
    'commonDependency("com.google.code.gson:gson")': ["com.google.code.gson:gson:2.11.0"],
    'commonDependency("org.fusesource.jansi", "jansi")': ["org.fusesource.jansi:jansi:2.4.0"],
    "libs.vavr": ["io.vavr:vavr:0.10.4"],
    "kotlinxCollectionsImmutable()": ["org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm:0.5.1"],
    "protobufLite()": ["org.jetbrains.kotlin:protobuf-lite:2.6.1-2"],
    'commonDependency("org.jetbrains.intellij.deps:log4j")': ["log4j:log4j:1.2.17"],
    "jpsModel()": [f"com.jetbrains.intellij.platform:jps-model:{IJ}"],
    "jpsModelImpl()": [f"com.jetbrains.intellij.platform:jps-model-impl:{IJ}"],
    '"org.jetbrains:annotations:13.0"': ["org.jetbrains:annotations:13.0"],
    '"javax.annotation:jsr250-api:1.0"': ["javax.annotation:jsr250-api:1.0"],
    # The Kotlin Gradle plugin adds kotlin-stdlib 2.4.21 (the Gradle-compatible modules use 2.2.21 in
    # the repository's build).
    "kotlinStdlib()": [],
    'kotlin("stdlib", coreDepsVersion)': [],
    '"org.jetbrains.kotlin:kotlin-stdlib:$coreDepsVersion"': [],
    # :dependencies:tools-jar-api: lib/tools.jar of a JDK 8.
    "toolsJarApi()": ["generated.local:tools-jar-api:1.8"],
    'project("tree-generator")': [],  # inside `if (isInIdeaSync)`: IDE-only
    'commonDependency("com.google.android", "android")': ["com.google.android:android:4.1.1.4"],
    'commonDependency("com.google.code.findbugs", "jsr305")': ["com.google.code.findbugs:jsr305:3.0.2"],
    'commonDependency("org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm")': ["org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm:0.5.1"],
    "intellijAnalysis()": [f"com.jetbrains.intellij.platform:analysis:{IJ}"],
    "libs.antlr.runtime": ["org.antlr:antlr4-runtime:4.13.2"],
    "libs.apache.commons.io": ["commons-io:commons-io:2.18.0"],
    "libs.apache.commons.lang": ["org.apache.commons:commons-lang3:3.18.0"],
    "libs.kotlinx.serialization.core": ["org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.7.3"],
    "libs.kotlinx.serialization.protobuf": ["org.jetbrains.kotlinx:kotlinx-serialization-protobuf-jvm:1.7.3"],
    "variantOf(libs.jline)": ["org.jline:jline:3.30.16:jdk8"],
}
# root build.gradle.kts projectsWithOptInToUnsafeCastFunctionsFromAddToStdLib (generated-build members)
UNSAFE_CAST_OPT_IN = {":compiler", ":compiler:backend.js", ":kotlin-build-common"}
HELPER_OPTINS = {  # buildsrc-compat tasks.kt
    "optInToExperimentalCompilerApi": "org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi",
    "optInToUnsafeDuringIrConstructionAPI": "org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI",
    "optInToObsoleteDescriptorBasedAPI": "org.jetbrains.kotlin.ir.ObsoleteDescriptorBasedAPI",
    "optInToK1Deprecation": "org.jetbrains.kotlin.K1Deprecation",
}


class Repo:
    """Project paths, directories and dependencies, read from the repository's Gradle files."""

    def __init__(self, root: Path):
        self.root = root
        s = (root / "settings.gradle.kts").read_text()
        dirs = {m.group(1): m.group(2) for m in re.finditer(
            r'project\("(:[^"]+)"\)\.projectDir\s*=\s*\n?\s*[Ff]ile\("\$rootDir/([^"]+)"\)', s)}
        self.P = {p: dirs.get(p, p[1:].replace(":", "/"))
                  for p in sorted(set(re.findall(r'"(:[A-Za-z0-9_.:-]+)"', s)))}
        self.info = {p: self._parse(p) for p in self.P if (root / self.P[p] / "build.gradle.kts").exists()}

    def _parse(self, p):
        txt = (self.root / self.P[p] / "build.gradle.kts").read_text()
        m = re.search(r"\ndependencies\s*\{", txt)
        if not m:
            return {"deps": [], "ext": [], "txt": txt}
        i = m.end(); depth = 1; j = i
        while depth and j < len(txt):
            depth += {"{": 1, "}": -1}.get(txt[j], 0); j += 1
        deps, ext = [], []
        for line in txt[i:j - 1].splitlines():
            s = line.strip()
            if s.startswith("//") or "isInIdeaSync" in s:
                continue
            mm = re.match(CONF + r"\((.*)\)", s)
            if not mm:
                if s and not s.startswith(("}", "if", "testFixtures", "test")):
                    ext.append("?? " + s)
                continue
            conf, arg = mm.group(1), mm.group(2)
            pm = re.search(r'project\(\s*(?:path\s*=\s*)?"(:[^"]+)"', arg)
            if pm and "projectTests" not in arg and "testFixtures" not in arg:
                deps.append((conf, pm.group(1), "configuration" in arg))
            else:
                ext.append(conf + ": " + arg)
        return {"deps": deps, "ext": ext, "txt": txt}

    def closure(self, roots):
        seen, st = set(), list(roots)
        while st:
            x = st.pop()
            if isinstance(EXTERNAL.get(x), str) and EXTERNAL[x].startswith(":"):
                st.append(EXTERNAL[x]); continue
            if x in seen or x in EXTERNAL:
                continue
            seen.add(x)
            for _c, d, _cfg in (self.info.get(x) or {"deps": []})["deps"]:
                st.append(d)
        return sorted(seen)


def stable_stdlib_projects(repo: Repo) -> set:
    """CompilerModules.projectsDependingOnStableStdlib (API version 2.2), by a small evaluator."""
    txt = (repo.root / "repo/kotlin-build-helpers/src/CompilerModules.kt").read_text()
    parts = re.split(r"\n    val (\w+)\s*=", txt)
    segs = dict(zip(parts[1::2], parts[2::2]))
    memo = {}

    def value(name):
        if name in memo:
            return memo[name]
        memo[name] = set()
        seg = re.sub(r"//[^\n]*", "", segs[name])
        out = set(re.findall(r'"(:[^"]+)"', seg))
        for ref in re.findall(r"\b([a-zA-Z]\w*)\b", seg):
            if ref in segs and ref != name:
                out |= value(ref)
        memo[name] = out
        return out

    return value("projectsDependingOnStableStdlib")


def strip_test_blocks(txt: str) -> str:
    """Drops `tasks.named<...>("compileTestKotlin") { ... }` blocks (test-only options)."""
    out, i = [], 0
    for m in re.finditer(r'tasks\.named<\w+>\("compileTest\w*"\)\s*\{', txt):
        if m.start() < i:
            continue
        out.append(txt[i:m.start()])
        j, depth = m.end(), 1
        while depth:
            depth += {"{": 1, "}": -1}.get(txt[j], 0)
            j += 1
        i = j
    out.append(txt[i:])
    return "".join(out)


def module_options(p: str, txt: str, stable: set, jdk8: str) -> dict:
    t = re.sub(r"//[^\n]*", "", strip_test_blocks(txt))
    opt_ins = []
    for m in re.finditer(r"optIn\.addAll\(\s*listOf\((.*?)\)\s*\)", t, re.S):
        opt_ins += re.findall(r'"([^"]+)"', m.group(1))
    opt_ins += re.findall(r'optIn\.add\("([^"]+)"\)', t)
    opt_ins += re.findall(r'optInTo\("([^"]+)"\)', t)
    for helper, fq in HELPER_OPTINS.items():
        if re.search(rf"\b{helper}\(\)", t):
            opt_ins.append(fq)
    free = re.findall(r'freeCompilerArgs\.add\("([^"]+)"\)', t)
    if p in UNSAFE_CAST_OPT_IN:
        free.append("-opt-in=org.jetbrains.kotlin.utils.addToStdlib.UnsafeCastFunction")
    # The repository's build compiles every module against JDK 8 (DEFAULT_JVM_TOOLCHAIN). Modules
    # that read javac internals from tools.jar compile against a JDK 8 here too, so tools.jar does
    # not clash with JDK 21's jdk.compiler module and JDK-internal APIs resolve.
    java_release_8 = "toolsJarApi()" in t
    if java_release_8:
        free.append(f"-jdk-home={jdk8}")
    if 'id("require-explicit-types")' in t:
        free.append("-XXexplicit-return-types=warning")
    jvm_default = "disable" if p == ":core:descriptors" else "no-compatibility"
    api = "2.2" if p in stable else "2.4"
    lang = "2.4"
    # gradle-plugins-common LanguageLevelLimitations.kt: modules that Gradle plugins load.
    limit = ("2.0" if 'id("gradle-plugin-published-compiler-dependency-configuration")' in t
             else "2.2" if 'id("gradle-plugin-compiler-dependency-configuration")' in t else None)
    # GradleCommon.kt configureKotlinCompileTasksGradleCompatibility(): the repository's build
    # compiles these with Kotlin 2.2.21 at LV/API 1.8, so without the newer-compiler arguments.
    gradle_compat = bool(re.search(
        r"\bconfigure(KotlinCompileTasksGradleCompatibility|BuildToolsApiVersionForGradleCompatibility)\(\)", t))
    if gradle_compat:
        api = lang = "2.0"  # repository: 1.8 with Kotlin 2.2.21; Kotlin 2.4.21 supports >= 2.0
        free += ["-Xsuppress-version-warnings", "-Xsam-conversions=class"]
    if limit and not gradle_compat:
        if p not in stable or float("2.2") > float(limit):
            api = limit
        lang = limit
        free.append("-Xsuppress-version-warnings")
    return {"optIns": sorted(set(opt_ins)), "free": free, "apiVersion": api, "languageVersion": lang,
            "jvmDefault": jvm_default, "gradleCompat": gradle_compat, "javaRelease8": java_release_8}


def dep_lines(repo: Repo, p: str, members: set) -> list:
    i = repo.info.get(p) or {"deps": [], "ext": []}
    lines = []
    for conf, d, _cfg in i["deps"]:
        conf = "api" if conf in ("embedded", "compileOnlyApi") else conf
        if d in EXTERNAL:
            if EXTERNAL[d] and EXTERNAL[d].startswith(":"):
                lines.append(f'{conf}(project("{EXTERNAL[d]}"))')
            elif EXTERNAL[d]:
                lines.append(f'{conf}("{EXTERNAL[d]}")')
            continue
        assert d in members, (p, d)
        lines.append(f'{conf}(project("{d}"))')
    for e in i["ext"]:
        if e.startswith("??"):
            continue
        conf, arg = e.split(": ", 1)
        conf = "api" if conf in ("embedded", "compileOnlyApi") else conf
        keys = sorted((k for k in LIBS if arg.startswith(k)), key=len)[-1:]
        if not keys and re.fullmatch(r'"[^"$:]+:[^"$:]+:[^"$:]+"', arg):  # a literal coordinate
            lines.append(f"{conf}({arg})")
            continue
        if not keys:
            raise SystemExit(f"unmapped external dependency in {p}: {e}")
        lines += [f'{conf}("{c}")' for c in LIBS[keys[0]]]
    return sorted(set(lines), key=lines.index)


def copy_sources(repo: Repo, p: str, dest: Path) -> dict:
    counts = {"kt": 0, "java": 0, "kt_bytes": 0}
    mdir = repo.root / repo.P[p]
    for root in ("src", "gen"):
        base = mdir / root
        if not base.is_dir():
            continue
        for f in sorted(base.rglob("*")):
            if f.suffix not in (".kt", ".java") or not f.is_file():
                continue
            if any(part in TEST_DIRS for part in f.relative_to(base).parts[:-1]):
                continue
            kind = "kotlin" if f.suffix == ".kt" else "java"
            # gen/ may repeat a src/ file name in the same package (ir.tree IrFileImpl.kt): own root.
            out = dest / ("src/main" if root == "src" else "gen") / kind / f.relative_to(base)
            if out.exists():
                raise SystemExit(f"duplicate source path {out} ({p})")
            out.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(f, out)
            counts["kt" if kind == "kotlin" else "java"] += 1
            if kind == "kotlin":
                counts["kt_bytes"] += f.stat().st_size
    return counts


def copy_resources(repo: Repo, p: str, dest: Path) -> None:
    """Module resources (resources/, jar-resources/) into src/main/resources: META-INF/services,
    extension XMLs and META-INF/compiler.version, which the compiler loads at run time."""
    for root in ("resources", "jar-resources"):
        base = repo.root / repo.P[p] / root
        if base.is_dir():
            for f in sorted(base.rglob("*")):
                if f.is_file():
                    out = dest / "src/main/resources" / f.relative_to(base)
                    out.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copyfile(f, out)


def real_module_names(repo: Repo, compiler_jar: Path) -> dict:
    """Module names as the repository's build names them: META-INF/<name>.kotlin_module in the
    published kotlin-compiler 2.4.21 jar (Java callers use internal names mangled with them)."""
    names = [n[len("META-INF/"):-len(".kotlin_module")]
             for n in zipfile.ZipFile(compiler_jar).namelist()
             if n.startswith("META-INF/") and n.endswith(".kotlin_module") and not n.startswith("META-INF/intellij.")]
    out = {}
    for p in repo.P:
        last = p.rsplit(":", 1)[1]
        hits = [m for m in names if m.endswith("_" + last) or m == last]
        out[p] = hits[0] if len(hits) == 1 else last
    return out


def write_standins(out: Path) -> None:
    """Writes kosabi-standins/*.txt and jvm-default-modes.txt with absolute paths into the generated
    build, from the kit's repository-relative lists (flat mode only)."""
    src = KIT / "flat" / "standins"
    if not src.is_dir():
        return
    dst = out / "kosabi-standins"
    shutil.rmtree(dst, ignore_errors=True)
    dst.mkdir()
    for f in sorted(src.glob("*.txt")):
        (dst / f.name).write_text("".join(f"{out}/{l}\n" for l in f.read_text().split()))
    jd = KIT / "flat" / "jvm-default-modes.txt"
    if jd.exists():
        lines = []
        for l in jd.read_text().splitlines():
            if l.strip() and not l.startswith("#"):
                mode, rel = l.split()
                lines.append(f"{mode} {out}/{rel}\n")
        (out / "jvm-default-modes.txt").write_text("".join(lines))


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", type=Path, default=KIT.parent.parent, help="Kotlin repository root")
    ap.add_argument("--out", type=Path, default=KIT / "build" / "generated")
    ap.add_argument("--deps", type=Path, default=KIT / "build" / "deps",
                    help="directory of make_deps.py: m2/ and kotlin-compiler-2.4.21.jar")
    ap.add_argument("--jdk8", type=Path, required=True, help="a JDK 8 home (for tools.jar modules)")
    ap.add_argument("--roots", type=Path, default=HERE / "compiler-modules.txt")
    a = ap.parse_args()
    repo = Repo(a.repo.resolve())
    out = a.out.resolve()
    deps_dir = a.deps.resolve()
    roots = [l.strip() for l in a.roots.read_text().splitlines() if l.strip() and not l.startswith("#")]
    stable = stable_stdlib_projects(repo)
    module_names = real_module_names(repo, deps_dir / f"kotlin-compiler-{KOTLIN_VERSION}.jar")
    members = repo.closure(roots)
    member_set = set(members)
    if (out / "modules").exists():
        shutil.rmtree(out / "modules")
    out.mkdir(parents=True, exist_ok=True)
    stats, opts = {}, {}
    for p in members:
        mdir = out / "modules" / repo.P[p]
        mdir.mkdir(parents=True, exist_ok=True)
        if p == ":kotlin-annotations-jvm":  # Groovy build.gradle: no deps, -Xallow-kotlin-package
            o = module_options(p, 'freeCompilerArgs.add("-Xallow-kotlin-package")', stable, str(a.jdk8))
        else:
            o = module_options(p, repo.info[p]["txt"], stable, str(a.jdk8))
        opts[p] = o
        body = ["dependencies {"] + [f"    {l}" for l in dep_lines(repo, p, member_set)] + ["}"]
        body += ["", "kotlin {", "    compilerOptions {"]
        body.append(f'        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.fromVersion("{o["apiVersion"]}"))')
        body.append(f'        moduleName.set("{module_names[p]}")')
        body.append(f'        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.fromVersion("{o["languageVersion"]}"))')
        if o["gradleCompat"]:
            body.append('        freeCompilerArgs.set(listOf("-opt-in=kotlin.RequiresOptIn", "-Xdont-warn-on-error-suppression", "-Xcontext-parameters", "-Xskip-prerelease-check"))')
        body.append(f'        freeCompilerArgs.add("-jvm-default={o["jvmDefault"]}")')
        for oi in o["optIns"]:
            body.append(f'        optIn.add("{oi}")')
        for fa in o["free"]:
            body.append(f'        freeCompilerArgs.add("{fa}")')
        body += ["    }"]
        has_gen = (repo.root / repo.P[p] / "gen").is_dir()
        if has_gen:
            body.append('    sourceSets.getByName("main").kotlin.srcDir("gen/kotlin")')
        body += ["}"]
        if has_gen:
            body.append('sourceSets.getByName("main").java.srcDir("gen/java")')
        if p == ":compiler:compiler.version":  # the version file carries the Kotlin version
            body.insert(0, "import org.apache.tools.ant.filters.ReplaceTokens\n")
            body.append(f'tasks.named<ProcessResources>("processResources") {{ inputs.property("compilerVersion", "{KOTLIN_VERSION}"); '
                        f'filesMatching("META-INF/compiler.version") {{ filter<ReplaceTokens>("tokens" to mapOf("snapshot" to "{KOTLIN_VERSION}")) }} }}')
        if o["javaRelease8"]:
            body.append('tasks.withType<JavaCompile>().configureEach { options.isFork = true; options.forkOptions.javaHome = file("' + str(a.jdk8) + '") }')
        body.append("")
        (mdir / "build.gradle.kts").write_text("\n".join(body))
        stats[p] = copy_sources(repo, p, mdir)
        copy_resources(repo, p, mdir)
    includes = "\n".join(f'include("{p}")\nproject("{p}").projectDir = file("modules/{repo.P[p]}")' for p in members)
    # Implicit parent projects (":compiler", ":js", ...) need an existing directory.
    parents = sorted({":".join(p.split(":")[:i]) for p in members for i in range(2, p.count(":") + 1)} - member_set)
    for par in parents:
        (out / "modules" / par[1:].replace(":", "/")).mkdir(parents=True, exist_ok=True)
        includes += f'\nproject("{par}").projectDir = file("modules/{par[1:].replace(":", "/")}")'
    tpl = (HERE / "templates" / "settings.gradle.kts").read_text()
    (out / "settings.gradle.kts").write_text(
        tpl.replace("@M2@", str(deps_dir / "m2"))
        + includes + "\n")
    shutil.copyfile(HERE / "templates" / "build.gradle.kts", out / "build.gradle.kts")
    gp = out / "gradle.properties"
    if not gp.exists():  # keep local edits (heap, workers) across regenerations
        shutil.copyfile(HERE / "templates" / "gradle.properties", gp)
    for f in sorted(KIT.glob("*/kosabi-modes.*.properties")):
        shutil.copyfile(f, out / f.name)
    write_standins(out)
    (out / "members.txt").write_text("\n".join(members) + "\n")
    (out / "modules.json").write_text(json.dumps(stats, indent=1))
    (out / "options.json").write_text(json.dumps(opts, indent=1))
    kt = sum(s["kt"] for s in stats.values())
    jv = sum(s["java"] for s in stats.values())
    print(f"generated {out}: modules={len(members)} kotlin_files={kt} java_files={jv}")


if __name__ == "__main__":
    main()

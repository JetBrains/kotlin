#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# make_headers.sh <headers dir> <Kosabi Gradle plugin jar>: the stand-ins of the flat configuration. Writes
# declaration-only copies of the main sources (src/, gen/) of every project in kosabi-modes.flat.properties to
# <headers dir>/kosabi-headers/<path from the repository root>, then <root>/kosabi-standins/*.txt: the stand-in
# lists of the `flatsi` projects (realbuild/standins) with absolute paths. Kotlin: headers/ (Header.kt) with the
# Kotlin 2.5.0-RC parser, which reads master's syntax; Java: the Kosabi plugin's JavaBodies.
# Keep <headers dir> outside build/: `clean` deletes build/. OFFLINE=1 runs Gradle offline.
set -eu
OUT=$(mkdir -p "${1:?headers dir}" && cd "$1" && pwd); PLUGIN_JAR=${2:?Kosabi Gradle plugin jar}
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd)
GRADLE_ARGS=(-q); [ "${OFFLINE:-0}" = 1 ] && GRADLE_ARGS+=(--offline)
"$ROOT/gradlew" "${GRADLE_ARGS[@]}" -p "$HERE/headers" installDist -PkotlinCompiler="${KOTLIN_COMPILER:-2.5.0-RC}"
LIST=$(mktemp -d)
(cd "$ROOT" && ./gradlew "${GRADLE_ARGS[@]}" -I "$HERE/projects.init.gradle" help -Pkosabi.projectsFile="$LIST/projects.tsv" > /dev/null)
python3 - "$ROOT" "$HERE/kosabi-modes.flat.properties" "$LIST" <<'PY'
import subprocess, sys
from pathlib import Path
root, modes, lst = Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3])
dirs = dict(l.rstrip("\n").split("\t") for l in open(lst / "projects.tsv"))
owner = {str(Path(d).relative_to(root)) if Path(d) != root else "": p for p, d in dirs.items()}
want = {":" + l.split("=")[0].replace("\\:", ":") for l in open(modes) if "=" in l and not l.startswith("#")}
files = {"kt": [], "java": []}
for f in subprocess.run(["git", "-C", str(root), "ls-files", "*.kt", "*.java"], capture_output=True, text=True).stdout.split():
    parts = f.split("/")
    for i in range(len(parts) - 1, 0, -1):
        rel = "/".join(parts[:i])
        if rel in owner:
            if owner[rel] in want and parts[i] in ("src", "gen"):
                files[f.rsplit(".", 1)[1]].append(f)
            break
for k, v in files.items():
    (lst / f"{k}.txt").write_text("".join(x + "\n" for x in sorted(v)))
PY
rm -rf "${OUT:?}/kosabi-headers"
(cd "$ROOT" && xargs "$HERE/headers/build/install/kosabi-standin-headers/bin/kosabi-standin-headers" \
    "$ROOT" "$OUT/kosabi-headers" < "$LIST/kt.txt")
STDLIB=$(ls "$HERE"/headers/build/install/kosabi-standin-headers/lib/kotlin-stdlib-[0-9]*.jar 2>/dev/null | head -1)
(cd "$ROOT" && xargs "${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$PLUGIN_JAR${STDLIB:+:$STDLIB}" \
    com.facebook.kosabi.gradle.JavaBodies "$ROOT" "$OUT/kosabi-headers" < "$LIST/java.txt" > /dev/null)
mkdir -p "$ROOT/kosabi-standins"
for f in "$HERE"/standins/*.txt; do
  sed "s#^kosabi-headers/#$OUT/kosabi-headers/#" "$f" > "$ROOT/kosabi-standins/$(basename "$f")"
done
echo "headers: $(find "$OUT/kosabi-headers" -type f -name '*.kt' | wc -l) Kotlin, $(find "$OUT/kosabi-headers" -type f -name '*.java' | wc -l) Java; $(ls "$HERE"/standins/*.txt | wc -l) stand-in lists"
rm -rf "${LIST:?}"
"$HERE/check_standins.py" "$ROOT" || { echo "make_headers: stand-in lists incomplete" >&2; exit 1; }

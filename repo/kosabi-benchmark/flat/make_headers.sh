#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# make_headers.sh <generated-build-dir> <kosabi-plugin-jar>: writes <dir>/kosabi-headers, a declarations-only copy of every
# module source of a generated build. Flat-mode modules read these files as stand-in sources (the
# kosabi-standins lists name the ones each module needs).
#   Kotlin: Header.kt (headers/): bodies emptied, signatures, inline bodies and the initializers that
#           carry an otherwise implicit type kept; line numbers preserved.
#   Java:   JavaBodies, a main class of the Kosabi Gradle plugin jar: method bodies stripped, unused
#           imports pruned.
# Run it again after any source change (for example after regenerating the build).
set -eu
DIR=$(cd "${1:?generated build dir}" && pwd)
PLUGIN_JAR=${2:?Kosabi Gradle plugin jar (com.facebook.kosabi), for JavaBodies}
HERE=$(cd "$(dirname "$0")" && pwd)
G=${GRADLE:-gradle}
(cd "$HERE/headers" && $G -q installDist)
rm -rf "${DIR:?}/kosabi-headers"
LIST=$(mktemp -d)
# Source roots of every module (output directories such as <module>/build are left out; a package may be named "build").
python3 - "$DIR" "$LIST" <<'EOF2'
import sys
from pathlib import Path
d, lst = Path(sys.argv[1]), Path(sys.argv[2])
dirs = [l.split('file("')[1].split('"')[0] for l in (d / "settings.gradle.kts").read_text().splitlines()
        if l.startswith('project("') and ".projectDir = file(" in l]
files = {"kt": [], "java": []}
for pd in dirs:
    for root in ("src/main/kotlin", "src/main/java", "gen/kotlin", "gen/java"):
        base = d / pd / root
        if base.is_dir():
            for f in base.rglob("*"):
                if f.is_file() and f.suffix in (".kt", ".java"):
                    files[f.suffix[1:]].append(str(f.relative_to(d)))
for k, v in files.items():
    (lst / f"{k}.txt").write_text("".join(x + "\n" for x in sorted(set(v))))
EOF2
# Paths relative to modules/; the tools write <out>/<path relative to the source root>.
(cd "$DIR" && xargs -a "$LIST/kt.txt" "$HERE/headers/build/install/kosabi-standin-headers/bin/kosabi-standin-headers" \
    "$DIR/modules" "$DIR/kosabi-headers")
# JavaBodies runs from the plugin jar. A plugin written in Kotlin also needs the Kotlin standard library:
# the one in Gradle's own distribution (lib/kotlin-stdlib-*.jar) is added when it is there.
GRADLE_DIST=$(cd "$(dirname "$(readlink -f "$(command -v "$G")")")/.." 2>/dev/null && pwd)
STDLIB=$(ls "${GRADLE_DIST:-/nonexistent}"/lib/kotlin-stdlib-[0-9]*.jar 2>/dev/null | head -1)
(cd "$DIR" && xargs -a "$LIST/java.txt" "${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$PLUGIN_JAR${STDLIB:+:$STDLIB}" \
    com.facebook.kosabi.gradle.JavaBodies "$DIR/modules" "$DIR/kosabi-headers" > /dev/null)
echo "headers: $(find "$DIR/kosabi-headers" -type f -name '*.kt' | wc -l) Kotlin, $(find "$DIR/kosabi-headers" -type f -name '*.java' | wc -l) Java"
rm -rf "${LIST:?}"

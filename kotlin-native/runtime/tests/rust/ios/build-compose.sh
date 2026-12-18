#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#

# Usage: bash build-compose.sh /path/to/temporary/output
# Install the macOS arm64 Kotlin/Native 2.5.0 distribution first, e.g.
# via a Kotlin 2.5.0 iosArm64 Gradle project. Set COMPOSE_KONAN_HOME to
# override its location. The local distribution must contain both runtimes.
set -euo pipefail

src=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$src/../../../../.." && pwd)
mkdir -p "${1:?Supply an output directory}"
out=$(cd "$1" && pwd)
linker=${KONANC:-"$root/kotlin-native/dist/bin/konanc"}
frontend=${COMPOSE_KONAN_HOME:-"$HOME/.konan/kotlin-native-prebuilt-macos-aarch64-2.5.0"}
if [[ ! -x "$frontend/bin/konanc" || ! -d "$frontend/klib/platform/ios_arm64" ]]; then
    echo "Expected Kotlin/Native 2.5.0 with iOS platform libraries in $frontend" >&2
    exit 1
fi

# Isolate dependency resolution from the compiler build. Keep absolute
# paths because different Maven groups can publish the same file name.
work=$(mktemp -d "$out/resolver.XXXXXXXX")
echo "rootProject.name = 'compose-ios-resolver'" > "$work/settings.gradle"
cat > "$work/build.gradle" <<'GRADLE'
repositories {
    google {
        content { includeGroupByRegex "androidx\\..*" }
    }
    mavenCentral()
}
configurations {
    ios {
        canBeResolved = true
        canBeConsumed = false
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage, "kotlin-api"))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category, "library"))
            attribute(Attribute.of('org.jetbrains.kotlin.platform.type', String), "native")
            attribute(Attribute.of('org.jetbrains.kotlin.native.target', String), "ios_arm64")
        }
    }
    composePlugin
}
dependencies {
    ios('org.jetbrains.compose.foundation:foundation:1.13.0')
    ios('org.jetbrains.compose.ui:ui-uikit:1.13.0')
    ios('org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0')
    composePlugin("org.jetbrains.kotlin:kotlin-compose-compiler-plugin-embeddable:2.5.0") { transitive = false }
}
tasks.register('resolve') {
    doLast {
        file('deps.txt').text = configurations.ios.files.collect { it.absolutePath }.sort().join('\n') + '\n'
        file('plugin.txt').text = configurations.composePlugin.singleFile.absolutePath
    }
}
GRADLE
"$root/gradlew" -p "$work" resolve --no-configuration-cache -q

# Use a matching released Compose plugin and front end only to serialize
# the application once. Both optimized binaries use the local compiler.
libs=()
while IFS= read -r lib; do libs+=(-library "$lib"); done < "$work/deps.txt"
"$frontend/bin/konanc" -target ios_arm64 -p library -Xplugin="$(cat "$work/plugin.txt")" \
    "${libs[@]}" "$src/Feed.kt" "$src/CollectionProbe.kt" "$src/ComposeFeed.kt" -o "$out/Mobile"

# Developer distributions can omit the platform klibs. Import just the
# transitive closure used by the app so unused iOS frameworks stay unlinked.
python3 - "$frontend/klib/platform/ios_arm64" "$work/deps.txt" "$out/Mobile.klib" > "$work/platform.txt" <<'PY'
import sys
import zipfile
from pathlib import Path

platform, deps, app = map(Path, sys.argv[1:])
pending = set()
seen = set()

def collect(data):
    for line in data.decode().splitlines():
        if line.startswith("depends="):
            for name in line.removeprefix("depends=").split():
                if name.startswith("org.jetbrains.kotlin.native.platform.") and name not in seen:
                    pending.add(name)

for lib in [app, *deps.read_text().splitlines()]:
    with zipfile.ZipFile(lib) as archive:
        collect(archive.read("default/manifest"))
while pending:
    name = pending.pop()
    seen.add(name)
    collect((platform / name / "default/manifest").read_bytes())
for name in sorted(seen):
    print(platform / name)
PY
while IFS= read -r lib; do libs+=(-library "$lib"); done < "$work/platform.txt"

link() {
    local variant=$1 enabled=$2 compiler=${3:-$linker}
    mkdir -p "$out/$variant"
    "$compiler" -target ios_arm64 -opt -produce framework -Xinclude="$out/Mobile.klib" \
        -Xbinary=gc=cms -Xbinary=rustRuntime="$enabled" -Xbinary=bundleId=org.jetbrains.bench.mobile \
        "${libs[@]}" -o "$out/$variant/Mobile"
}
link cpp false &
cpp=$!
link rust true &
rust=$!
result=0
wait "$cpp" || result=1
wait "$rust" || result=1
if (( result )); then exit 1; fi
cmp "$out/cpp/Mobile.framework/Headers/Mobile.h" "$out/rust/Mobile.framework/Headers/Mobile.h"
if [[ -n "${PRIOR_KONANC:-}" ]]; then
    link prior true "$PRIOR_KONANC"
    cmp "$out/cpp/Mobile.framework/Headers/Mobile.h" "$out/prior/Mobile.framework/Headers/Mobile.h"
fi

#!/usr/bin/env bash
#
# Generates a synthetic multi-module Kotlin project for profiling the task-backed import models POC.
#
#   generate-project.sh <target-dir> [jvm-modules=20] [kmp-modules=10] [kotlin-version=2.5.255-SNAPSHOT] [konan-data-dir]
#
# Layout: `jvm-N` modules (kotlin("jvm"), main + test) and `kmp-N` modules (kotlin("multiplatform"), jvm + linuxX64).
# Every module depends on its predecessor of the same kind; every JVM module additionally depends on one KMP module,
# and all modules have an external dependency, so dependency resolution is a realistic part of the model computation.
# The Kotlin Gradle plugin is resolved from `mavenLocal()` — run `./gradlew install` in the Kotlin repository first.
set -euo pipefail

TARGET_DIR=${1:?"target directory is required"}
JVM_MODULES=${2:-20}
KMP_MODULES=${3:-10}
KOTLIN_VERSION=${4:-2.5.255-SNAPSHOT}
KONAN_DATA_DIR=${5:-}

mkdir -p "$TARGET_DIR"
TARGET_DIR=$(cd "$TARGET_DIR" && pwd)

cat > "$TARGET_DIR/settings.gradle.kts" <<EOF
pluginManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version "$KOTLIN_VERSION"
        id("org.jetbrains.kotlin.multiplatform") version "$KOTLIN_VERSION"
    }
}

dependencyResolutionManagement {
    repositories {
        mavenLocal()
        mavenCentral()
    }
}

rootProject.name = "import-models-profiler-project"
EOF

{
    echo "org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g"
    echo "org.gradle.parallel=true"
    echo "kotlin.native.ignoreDisabledTargets=true"
    echo "kotlin.mpp.stability.nowarn=true"
    if [[ -n "$KONAN_DATA_DIR" ]]; then
        echo "konan.data.dir=$KONAN_DATA_DIR"
    fi
} > "$TARGET_DIR/gradle.properties"

# Root project deliberately has no Kotlin plugin: the model builder must not be requested for it.
cat > "$TARGET_DIR/build.gradle.kts" <<EOF
// root project of the import models profiling fixture
EOF

for ((i = 1; i <= KMP_MODULES; i++)); do
    module="kmp-$i"
    echo "include(\":$module\")" >> "$TARGET_DIR/settings.gradle.kts"
    mkdir -p "$TARGET_DIR/$module/src/commonMain/kotlin" "$TARGET_DIR/$module/src/commonTest/kotlin" \
        "$TARGET_DIR/$module/src/jvmMain/kotlin" "$TARGET_DIR/$module/src/linuxX64Main/kotlin"
    previous=""
    if ((i > 1)); then
        previous="                implementation(project(\":kmp-$((i - 1))\"))"
    fi
    cat > "$TARGET_DIR/$module/build.gradle.kts" <<EOF
plugins {
    kotlin("multiplatform")
}

kotlin {
    jvm()
    linuxX64()

    sourceSets {
        commonMain {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
$previous
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
EOF
    cat > "$TARGET_DIR/$module/src/commonMain/kotlin/Kmp$i.kt" <<EOF
package kmp$i

expect fun platformName$i(): String

class Kmp$i {
    fun describe(): String = "kmp-$i on \${platformName$i()}"
}
EOF
    cat > "$TARGET_DIR/$module/src/jvmMain/kotlin/Kmp${i}Jvm.kt" <<EOF
package kmp$i

actual fun platformName$i(): String = "jvm"
EOF
    cat > "$TARGET_DIR/$module/src/linuxX64Main/kotlin/Kmp${i}Linux.kt" <<EOF
package kmp$i

actual fun platformName$i(): String = "linuxX64"
EOF
    cat > "$TARGET_DIR/$module/src/commonTest/kotlin/Kmp${i}Test.kt" <<EOF
package kmp$i

import kotlin.test.Test
import kotlin.test.assertTrue

class Kmp${i}Test {
    @Test
    fun describes() = assertTrue(Kmp$i().describe().startsWith("kmp-$i"))
}
EOF
done

for ((i = 1; i <= JVM_MODULES; i++)); do
    module="jvm-$i"
    echo "include(\":$module\")" >> "$TARGET_DIR/settings.gradle.kts"
    mkdir -p "$TARGET_DIR/$module/src/main/kotlin" "$TARGET_DIR/$module/src/test/kotlin"
    dependencies="    implementation(\"org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2\")"
    if ((i > 1)); then
        dependencies+=$'\n'"    implementation(project(\":jvm-$((i - 1))\"))"
    fi
    if ((KMP_MODULES > 0)); then
        dependencies+=$'\n'"    implementation(project(\":kmp-$(((i - 1) % KMP_MODULES + 1))\"))"
    fi
    cat > "$TARGET_DIR/$module/build.gradle.kts" <<EOF
plugins {
    kotlin("jvm")
}

dependencies {
$dependencies
    testImplementation(kotlin("test"))
}
EOF
    cat > "$TARGET_DIR/$module/src/main/kotlin/Jvm$i.kt" <<EOF
package jvm$i

class Jvm$i {
    fun describe(): String = "jvm-$i"
}
EOF
    cat > "$TARGET_DIR/$module/src/test/kotlin/Jvm${i}Test.kt" <<EOF
package jvm$i

import kotlin.test.Test
import kotlin.test.assertEquals

class Jvm${i}Test {
    @Test
    fun describes() = assertEquals("jvm-$i", Jvm$i().describe())
}
EOF
done

echo "Generated $JVM_MODULES JVM + $KMP_MODULES KMP modules in $TARGET_DIR (Kotlin $KOTLIN_VERSION)"

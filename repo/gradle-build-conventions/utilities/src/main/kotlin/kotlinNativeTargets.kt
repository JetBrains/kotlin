/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.Project
import org.gradle.api.file.RegularFile

/**
 * `native/targets/kotlin-native-targets.yaml`: the single source of truth for Kotlin/Native targets and hosts.
 * See native/targets/generator/README.md.
 */
val Project.kotlinNativeTargetsFile: RegularFile
    get() = isolated.rootProject.projectDirectory.file("native/targets/kotlin-native-targets.yaml")

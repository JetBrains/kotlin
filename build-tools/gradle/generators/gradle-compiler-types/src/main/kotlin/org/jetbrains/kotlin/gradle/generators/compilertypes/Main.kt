/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compilertypes

import java.nio.file.Paths
import java.util.logging.Logger

private val logger = Logger.getLogger("GenerateGradleCompilerTypes")

fun main(args: Array<String>) {
    if (args.isEmpty()) {
        logger.severe("Error: Missing arguments. Usage: <generation_dir>")
        return
    }

    val genDirectoryPath = Paths.get(args[0])
    logger.info("Gen dir: $genDirectoryPath")

    // TODO: Migrate the generators from 'generators/tests/.../arguments/GenerateGradleCompilerTypes.kt'
}

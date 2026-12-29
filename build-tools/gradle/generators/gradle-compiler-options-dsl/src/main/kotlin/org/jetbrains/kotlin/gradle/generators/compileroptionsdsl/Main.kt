/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import java.util.logging.Logger

private val logger = Logger.getLogger("GenerateGradleCompilerOptionsDsl")

fun main(args: Array<String>) {
    if (args.size != 2) {
        logger.severe("Error: Wrong arguments. Usage: <kgp_api_src_dir> <kgp_src_dir>")
        return
    }

    // TODO: migrate 'GenerateGradleOptions.kt' from ':generators' here
    logger.info("KGP API dir: ${args[0]}, KGP dir: ${args[1]}")
}

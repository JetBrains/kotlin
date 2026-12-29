/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import org.jetbrains.kotlin.utils.Printer
import java.io.File
import java.util.logging.Logger

private val logger = Logger.getLogger("GenerateGradleCompilerOptionsDsl")

fun main(args: Array<String>) {
    if (args.size != 2) {
        logger.severe("Error: Wrong arguments. Usage: <kgp_api_src_dir> <kgp_src_dir>")
        return
    }

    val kgpApiSrcDir = File(args[0])
    val kgpSrcDir = File(args[1])
    logger.info("KGP API dir: $kgpApiSrcDir, KGP dir: $kgpSrcDir")

    val writeToFile: (File, Printer.() -> Unit) -> Unit = { file, fn ->
        val content = printToString(fn)
        if (!file.exists() || file.readText().replace("\r\n", "\n") != content) {
            file.parentFile.mkdirs()
            file.writeText(content)
            logger.info("File written: $file")
        }
    }
    generateKotlinGradleOptions(kgpApiSrcDir, kgpSrcDir, writeToFile)
    generateUnsupportedGradleLanguageVersionsMetadata(kgpSrcDir, writeToFile)
}

internal fun printToString(fn: Printer.() -> Unit): String {
    val builder = StringBuilder()
    Printer(builder).fn()
    // Printer uses the platform line separator; normalize to LF to have stable output on all OSes
    return builder.toString().replace("\r\n", "\n")
}

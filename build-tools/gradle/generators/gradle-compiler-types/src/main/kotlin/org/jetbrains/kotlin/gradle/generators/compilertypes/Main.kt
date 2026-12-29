/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compilertypes

import org.jetbrains.kotlin.utils.Printer
import java.io.File
import java.util.logging.Logger

private val logger = Logger.getLogger("GenerateGradleCompilerTypes")

fun generateGradleCompilerTypes(destDir: File, withPrinterToFile: (targetFile: File, Printer.() -> Unit) -> Unit) {
    // Common
    generateKotlinVersion(destDir, withPrinterToFile)

    // Jvm
    generateJvmTarget(destDir, withPrinterToFile)

    // Js
    generateJsMainFunctionExecutionMode(destDir, withPrinterToFile)
    generateJsModuleKind(destDir, withPrinterToFile)
    generateJsSourceMapEmbedMode(destDir, withPrinterToFile)
    generateJsSourceMapNamesPolicy(destDir, withPrinterToFile)
}

fun main(args: Array<String>) {
    if (args.isEmpty()) {
        logger.severe("Error: Missing arguments. Usage: <generation_dir>")
        return
    }

    val genDirectory = File(args[0])
    logger.info("Gen dir: $genDirectory")

    generateGradleCompilerTypes(genDirectory) { file, fn ->
        val content = printToString(fn)
        if (!file.exists() || file.readText().replace("\r\n", "\n") != content) {
            file.parentFile.mkdirs()
            file.writeText(content)
            logger.info("File written: $file")
        }
    }
}

internal fun printToString(fn: Printer.() -> Unit): String {
    val builder = StringBuilder()
    Printer(builder).fn()
    // Printer uses the platform line separator; normalize to LF to have stable output on all OSes
    return builder.toString().replace("\r\n", "\n")
}

/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compilertypes

import org.jetbrains.kotlin.arguments.dsl.types.JsMainCallMode
import org.jetbrains.kotlin.arguments.dsl.types.JsModuleKind
import org.jetbrains.kotlin.arguments.dsl.types.SourceMapEmbedSources
import org.jetbrains.kotlin.arguments.dsl.types.SourceMapNamesPolicy
import org.jetbrains.kotlin.utils.Printer
import java.io.File

internal fun generateJsMainFunctionExecutionMode(
    apiDir: File,
    filePrinter: (targetFile: File, Printer.() -> Unit) -> Unit
) {
    val modeFqName = "org.jetbrains.kotlin.gradle.dsl.JsMainFunctionExecutionMode"
    filePrinter(fileFromFqName(apiDir, modeFqName)) {
        generateDeclaration(
            modifiers = "enum class",
            type = modeFqName,
            afterType = "(val mode: String)",
            declarationKDoc = "@param mode",
        ) {
            val modes = hashMapOf(*JsMainCallMode.entries.map { it.name to it.modeName }.toTypedArray())

            for ([key, value] in modes) {
                println("/***/")
                println("$key(\"$value\"),")
            }
            println(";")

            println()
            println("/***/")
            println("companion object {")
            withIndent {
                println("/***/")
                println("@JvmStatic")
                println("fun fromMode(mode: String): JsMainFunctionExecutionMode =")
                println("    JsMainFunctionExecutionMode.values().firstOrNull { it.mode == mode }")
                println("        ?: throw IllegalArgumentException(")
                println($$"            \"Unknown main function execution mode: $mode,\\navailable modes: ${JsMainFunctionExecutionMode.values().joinToString { it.mode }}\\n\" +")
                println("                    \"Prefer configuring 'main' value via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl\"")
                println("        )")
            }
            println("}")
        }
    }
}

internal fun generateJsModuleKind(
    apiDir: File,
    filePrinter: (targetFile: File, Printer.() -> Unit) -> Unit
) {
    val jsModuleKindFqName = "org.jetbrains.kotlin.gradle.dsl.JsModuleKind"
    filePrinter(fileFromFqName(apiDir, jsModuleKindFqName)) {
        generateDeclaration(
            modifiers = "enum class",
            type = jsModuleKindFqName,
            afterType = "(val kind: String)",
            declarationKDoc = "@param kind",
        ) {
            val kinds = hashMapOf(*JsModuleKind.entries.map { "MODULE_${it.name}" to it.kindName }.toTypedArray())

            for ([key, value] in kinds) {
                println("/***/")
                println("$key(\"$value\"),")
            }
            println(";")

            println()
            println("/***/")
            println("companion object {")
            withIndent {
                println("/***/")
                println("@JvmStatic")
                println("fun fromKind(kind: String): JsModuleKind =")
                println("    JsModuleKind.values().firstOrNull { it.kind == kind }")
                println("        ?: throw IllegalArgumentException(")
                println($$"            \"Unknown JS module kind: $kind,\\navailable kinds: ${JsModuleKind.values().joinToString { it.kind }}\\n\" +")
                println("                    \"Prefer configuring 'moduleKind' value via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl\"")
                println("        )")
            }
            println("}")
        }
    }
}

internal fun generateJsSourceMapEmbedMode(
    apiDir: File,
    filePrinter: (targetFile: File, Printer.() -> Unit) -> Unit
) {
    val jsSourceMapEmbedKindFqName = "org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode"
    filePrinter(fileFromFqName(apiDir, jsSourceMapEmbedKindFqName)) {
        generateDeclaration(
            modifiers = "enum class",
            type = jsSourceMapEmbedKindFqName,
            afterType = "(val mode: String)",
            declarationKDoc = "@param mode",
        ) {
            val modes = hashMapOf(*SourceMapEmbedSources.entries.map { "SOURCE_MAP_SOURCE_CONTENT_${it.name}" to it.modeName }.toTypedArray())

            for ([key, value] in modes) {
                println("/***/")
                println("$key(\"$value\"),")
            }
            println(";")

            println()
            println("/***/")
            println("companion object {")
            withIndent {
                println("/***/")
                println("@JvmStatic")
                println("fun fromMode(mode: String): JsSourceMapEmbedMode =")
                println("    JsSourceMapEmbedMode.values().firstOrNull { it.mode == mode }")
                println("        ?: throw IllegalArgumentException(")
                println($$"            \"Unknown JS source map embed mode: $mode,\\navailable modes: ${JsSourceMapEmbedMode.values().joinToString { it.mode }}\\n\" +")
                println("                    \"Prefer configuring 'sourceMapEmbedSources' value via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl\"")
                println("        )")
            }
            println("}")
        }
    }
}

internal fun generateJsSourceMapNamesPolicy(
    apiDir: File,
    filePrinter: (targetFile: File, Printer.() -> Unit) -> Unit
) {
    val jsSourceMapNamesPolicyFqName = "org.jetbrains.kotlin.gradle.dsl.JsSourceMapNamesPolicy"
    filePrinter(fileFromFqName(apiDir, jsSourceMapNamesPolicyFqName)) {
        generateDeclaration(
            modifiers = "enum class",
            type = jsSourceMapNamesPolicyFqName,
            afterType = "(val policy: String)",
            declarationKDoc = "@param policy",
        ) {
            val modes = hashMapOf(*SourceMapNamesPolicy.entries.map {
                // Keep constant names the same as in the previously used 'K2JsArgumentConstants'
                val suffix = if (it == SourceMapNamesPolicy.FULLY_QUALIFIED_NAMES) "FQ_NAMES" else it.name
                "SOURCE_MAP_NAMES_POLICY_$suffix" to it.policyName
            }.toTypedArray())

            for ([key, value] in modes) {
                println("/***/")
                println("$key(\"$value\"),")
            }
            println(";")

            println()
            println("/***/")
            println("companion object {")
            withIndent {
                println("/***/")
                println("@JvmStatic")
                println("fun fromPolicy(policy: String): JsSourceMapNamesPolicy =")
                println("    JsSourceMapNamesPolicy.values().firstOrNull { it.policy == policy }")
                println("        ?: throw IllegalArgumentException(")
                println($$"            \"Unknown JS source map names policy: $policy,\\navailable policies: ${JsSourceMapNamesPolicy.values().joinToString{ it.policy }}\\n\" +")
                println("                    \"Prefer configuring 'sourceMapNamesPolicy' value via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl\"")
                println("        )")
            }
            println("}")
        }
    }
}

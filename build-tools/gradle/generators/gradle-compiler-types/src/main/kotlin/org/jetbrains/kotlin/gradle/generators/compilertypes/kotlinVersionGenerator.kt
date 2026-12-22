/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compilertypes

import org.jetbrains.kotlin.arguments.dsl.types.KotlinVersion
import org.jetbrains.kotlin.utils.Printer
import java.io.File

private const val REMOVAL_NOTICE = "Scheduled for removal in Kotlin 2.7."

/**
 * ApiVersion and LanguageVersion are almost the same in the compiler api, so Gradle DSL options
 * exposes KotlinVersion that covers both of them.
 */
internal fun generateKotlinVersion(
    apiDir: File,
    filePrinter: (targetFile: File, Printer.() -> Unit) -> Unit
) {
    val kotlinVersionFqName = "org.jetbrains.kotlin.gradle.dsl.KotlinVersion"
    val latestStable = latestStableKotlinVersion()
    val latestStableRelease = latestStable.releaseVersionsMetadata.stabilizedVersion!!
    val latestStableSuffix = latestStable.versionName.replace('.', '_')
    filePrinter(fileFromFqName(apiDir, kotlinVersionFqName)) {
        generateDeclaration(
            modifiers = "@Deprecated(\"Use '$BTA_KOTLIN_VERSION' instead, " +
                    "for example 'V$latestStableSuffix' instead of 'KOTLIN_$latestStableSuffix'. " +
                    "In Kotlin code outside of a 'compilerOptions {}' block, also import 'org.jetbrains.kotlin.gradle.dsl.assign' for '=' " +
                    "or 'org.jetbrains.kotlin.gradle.dsl.set' for 'set()'. " +
                    "In Groovy, use '=': 'set()' and 'convention()' accept only this type. " +
                    "Entries of versions that the compiler deprecated or removed require an opt-in to " +
                    "'org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument' or 'org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument'. " +
                    "$REMOVAL_NOTICE\")\nenum class",
            type = kotlinVersionFqName,
            afterType = "(val version: String)",
            declarationKDoc = "@param version",
        ) {
            for (languageVersion in KotlinVersion.entries) {
                val lifecycle = languageVersion.releaseVersionsMetadata
                val prefix = when {
                    lifecycle.removedVersion.isReachedBy(latestStableRelease) -> "@Deprecated(\"Unsupported by the default compiler ${latestStable.versionName}. Requires a 'kotlin.compilerVersion' that supports it.\") "
                    lifecycle.deprecatedVersion.isReachedBy(latestStableRelease) -> "@Deprecated(\"Will be removed soon\") "
                    else -> ""
                }

                println("/***/")
                println("${prefix}KOTLIN_${languageVersion.versionName.replace('.', '_')}(\"${languageVersion.versionName}\"),")
            }
            println(";")

            println()
            println("/***/")
            println("companion object {")
            withIndent {
                println("/***/")
                println("@Deprecated(\"Find the '$BTA_KOTLIN_VERSION' entry with the same 'stringValue' instead. $REMOVAL_NOTICE\")")
                println("@JvmStatic")
                println("fun fromVersion(version: String): KotlinVersion =")
                println("    KotlinVersion.values().firstOrNull { it.version == version }")
                println("        ?: throw IllegalArgumentException(")
                println($$"            \"Unknown Kotlin version: $version,\\navailable versions are ${KotlinVersion.values().joinToString { it.version }}\\n\" +")
                println("                    \"Prefer configuring 'apiVersion' or 'languageVersion' values via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl\"")
                println("        )")
                println()
                println("/***/")
                println("@Deprecated(\"Leave 'apiVersion' and 'languageVersion' unset to use the compiler's default version. $REMOVAL_NOTICE\")")
                println("@JvmStatic")
                println("val DEFAULT = KOTLIN_$latestStableSuffix")
            }
            println("}")
        }
    }
}

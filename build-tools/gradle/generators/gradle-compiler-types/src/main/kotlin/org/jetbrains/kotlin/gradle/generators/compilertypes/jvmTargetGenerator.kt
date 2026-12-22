/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compilertypes

import org.jetbrains.kotlin.arguments.dsl.types.JvmTarget
import org.jetbrains.kotlin.utils.Printer
import java.io.File

internal fun generateJvmTarget(
    apiDir: File,
    filePrinter: (targetFile: File, Printer.() -> Unit) -> Unit
) {
    val jvmTargetFqName = "org.jetbrains.kotlin.gradle.dsl.JvmTarget"
    filePrinter(fileFromFqName(apiDir, jvmTargetFqName)) {
        generateDeclaration(
            modifiers = "enum class",
            type = jvmTargetFqName,
            afterType = "(val target: String)",
            declarationKDoc = "@param target",
        ) {
            val latestStableRelease = latestStableKotlinVersion().releaseVersionsMetadata.stabilizedVersion!!
            for (jvmTarget in JvmTarget.entries) {
                if (jvmTarget.releaseVersionsMetadata.removedVersion.isReachedBy(latestStableRelease)) continue
                println("/***/")
                println("${jvmTarget.constantName()}(\"${jvmTarget.targetName}\"),")
            }
            println(";")

            println()
            println("/***/")
            println("companion object {")
            withIndent {
                println("/***/")
                println("@JvmStatic")
                println("fun fromTarget(target: String): JvmTarget =")
                println("    JvmTarget.values().firstOrNull { it.target == target }")
                println("        ?: throw IllegalArgumentException(")
                println($$"            \"Unknown Kotlin JVM target: $target,\\navailable targets are ${JvmTarget.values().joinToString { it.target }}\\n\" +")
                println("                    \"Prefer configuring 'jvmTarget' value via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl\"")
                println("        )")
                println()
                println("/***/")
                println("@JvmStatic")
                println("val DEFAULT = ${JvmTarget.jvm1_8.constantName()}")
            }
            println("}")
        }
    }
}

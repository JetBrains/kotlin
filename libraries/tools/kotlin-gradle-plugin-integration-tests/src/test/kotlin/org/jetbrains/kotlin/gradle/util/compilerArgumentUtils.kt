/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.util

import org.gradle.testkit.runner.BuildResult
import org.jetbrains.kotlin.cli.common.arguments.*
import org.jetbrains.kotlin.gradle.testbase.extractBuildToolsApiCompilerArguments
import kotlin.reflect.KClass

@Suppress("DEPRECATION")
inline fun <reified T : CommonCompilerArguments> BuildResult.parseCompilerArguments(): T {
    return parseCompilerArguments(T::class)
}

@Suppress("DEPRECATION")
fun <T : CommonCompilerArguments> BuildResult.parseCompilerArguments(type: KClass<T>): T {
    return parseCompilerArgumentsFromBuildOutput(type, output)
}

@Suppress("DEPRECATION")
fun <T : CommonCompilerArguments> parseCompilerArgumentsFromBuildOutput(type: KClass<T>, buildOutput: String): T {
    val arguments = if (KONANC_ARGUMENTS_DELIMITER in buildOutput) {
        findCommandLineArguments(buildOutput).lines().map { it.trim() }
    } else {
        // The K/N klib compilation via the Build Tools API logs the arguments in another format
        requireNotNull(extractBuildToolsApiCompilerArguments(buildOutput)) { "No compiler arguments found in the build output" }
    }
    return parseCommandLineArguments(type, arguments)
}

private const val KONANC_ARGUMENTS_DELIMITER = "Arguments = ["

fun findCommandLineArguments(buildOutput: String): String {
    require(KONANC_ARGUMENTS_DELIMITER in buildOutput)

    return buildOutput
        .substringAfter(KONANC_ARGUMENTS_DELIMITER)
        .substringBefore("]")
}

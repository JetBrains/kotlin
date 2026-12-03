/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.utils

import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.io.File

internal var K2JVMCompilerArguments.destinationAsFile: File
    get() = File(destination)
    set(value) {
        destination = value.absolutePath
    }

internal var K2JVMCompilerArguments.classpathAsList: List<File>
    get() = classpath.orEmpty().split(File.pathSeparator).map(::File)
    set(value) {
        classpath = value.joinToString(separator = File.pathSeparator, transform = { it.absolutePath })
    }

internal const val LANGUAGE_VERSION_ARGUMENT = "-language-version"
internal const val API_VERSION_ARGUMENT = "-api-version"

internal fun CommonCompilerArguments.overrideLanguageAndApiVersionIfSetInFreeArgs() {
    val languageVersionFromFreeArgs = freeArgs.findLastKotlinVersionOrNull(LANGUAGE_VERSION_ARGUMENT)
    val apiVersionFromFreeArgs = freeArgs.findLastKotlinVersionOrNull(API_VERSION_ARGUMENT)

    if (apiVersionFromFreeArgs != null) {
        apiVersion = apiVersionFromFreeArgs.version
    } else if (languageVersionFromFreeArgs != null && isDefaultApiVersionHigherThan(languageVersionFromFreeArgs)) {
        apiVersion = languageVersionFromFreeArgs.version
    }

    if (languageVersionFromFreeArgs != null) {
        languageVersion = languageVersionFromFreeArgs.version
    }
}

private fun CommonCompilerArguments.isDefaultApiVersionHigherThan(newLanguageVersion: KotlinVersion): Boolean {
    val currentApiVersion = apiVersion?.toKotlinVersionOrNull()
    if (currentApiVersion == null) {
        return false
    }

    val isSameAsCurrentLanguageVersion = apiVersion == languageVersion
    if (!isSameAsCurrentLanguageVersion) {
        return false
    }

    return currentApiVersion > newLanguageVersion
}

internal fun KotlinCommonCompilerOptions.languageVersionFromFreeArgsOrOptions(): KotlinVersion? {
    val languageVersionFromFreeArgs = freeCompilerArgs.get().findLastKotlinVersionOrNull(LANGUAGE_VERSION_ARGUMENT)
    if (languageVersionFromFreeArgs != null) {
        return languageVersionFromFreeArgs
    }

    return languageVersion.orNull
}

private fun List<String>.findLastKotlinVersionOrNull(argumentName: String): KotlinVersion? {
    val value = findLastArgumentValueOrNull(argumentName)
    return value?.toKotlinVersionOrNull()
}

internal fun List<String>.findLastArgumentValueOrNull(argumentName: String): String? {
    val argumentNameWithEquals = "$argumentName="
    var lastArgumentValue: String? = null

    forEachIndexed { index, currentArgument ->
        if (currentArgument == argumentName) {
            lastArgumentValue = getOrNull(index + 1)
        } else if (currentArgument.startsWith(argumentNameWithEquals)) {
            lastArgumentValue = currentArgument.removePrefix(argumentNameWithEquals)
        }
    }

    if (lastArgumentValue.isNullOrEmpty()) {
        return null
    }
    return lastArgumentValue
}

internal fun String.toKotlinVersionOrNull(): KotlinVersion? {
    return KotlinVersion.entries.firstOrNull { kotlinVersion ->
        kotlinVersion.version == this
    }
}

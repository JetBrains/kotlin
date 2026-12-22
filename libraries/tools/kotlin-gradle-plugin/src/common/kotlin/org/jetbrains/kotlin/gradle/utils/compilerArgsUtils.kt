/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.utils

import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.btaLanguageVersion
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
        apiVersion = apiVersionFromFreeArgs.stringValue
    } else if (languageVersionFromFreeArgs != null && isApiVersionHigherThan(languageVersionFromFreeArgs)) {
        apiVersion = languageVersionFromFreeArgs.stringValue
    }

    if (languageVersionFromFreeArgs != null) {
        languageVersion = languageVersionFromFreeArgs.stringValue
    }
}

private fun CommonCompilerArguments.isApiVersionHigherThan(version: KotlinVersion): Boolean {
    val currentApiVersion = apiVersion?.toKotlinVersionOrNull() ?: return false
    return currentApiVersion > version
}

internal fun KotlinCommonCompilerOptions.languageVersionFromFreeArgsOrOptions(): KotlinVersion? {
    val languageVersionFromFreeArgs = freeCompilerArgs.get().findLastKotlinVersionOrNull(LANGUAGE_VERSION_ARGUMENT)
    if (languageVersionFromFreeArgs != null) {
        return languageVersionFromFreeArgs
    }

    return btaLanguageVersion.orNull
}

internal fun KotlinCommonCompilerOptions.languageVersionFromFreeArgs(providers: ProviderFactory): Provider<KotlinVersion> =
    freeCompilerArgs.mapOrNull(providers) { it.findLastKotlinVersionOrNull(LANGUAGE_VERSION_ARGUMENT) }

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
        kotlinVersion.stringValue == this
    }
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.jvm

import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.compilerRunner.btapi.KgpCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJvmCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.setTypedValuesTo
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.gradle.utils.destinationAsFile
import java.io.File

/**
 * Inputs of a Kotlin/JVM compilation via the Build Tools API.
 */
internal class KgpJvmCompilationArguments(
    val destination: File,
) : KgpCompilationArguments {
    val compilerArguments = KgpJvmCompilerArgumentsBuilder()

    var sources: List<File> = emptyList()

    var multiPlatform: Boolean = false
    var pluginOptions: List<String> = emptyList()
    var pluginClasspaths: List<String> = emptyList()
    var fragments: List<String> = emptyList()
    var fragmentRefines: List<String> = emptyList()
    var fragmentSources: List<String> = emptyList()
    var fragmentDependencies: List<String> = emptyList()
    var fragmentFriendDependencies: List<String> = emptyList()
    var commonSources: List<String> = emptyList()
    var separateKmpCompilationScheme: Boolean = false
    var useMetadataOnIncrementalClasspath: Boolean = false

    override fun toCompilerArguments(): K2JVMCompilerArguments {
        // We could not derive CLI args values from BTA-API itself, so here we are copying BTA-IMPL behavior
        // See `JvmCompilerArgumentsImpl.toArgumentStrings()`
        val arguments = K2JVMCompilerArguments().also { compilerArguments.setTypedValuesTo(it) }
        // The parser merges array values only within a single call, so the typed values are parsed again together with the free ones
        parseCommandLineArguments(
            arguments.toArgumentStrings(allowArgFileInValues = false) + compilerArguments.commandLineArguments,
            arguments,
        )
        // `-XXLanguage` values are kept in `manuallyConfiguredFeatures`, while their parsed form is not serializable
        // and would be rendered by `toArgumentStrings` once more
        arguments.internalArguments = emptyList()

        arguments.multiPlatform = multiPlatform || arguments.multiPlatform
        arguments.pluginOptions = pluginOptions.toTypedArray() + arguments.pluginOptions
        arguments.pluginClasspaths = pluginClasspaths.toTypedArray() + arguments.pluginClasspaths
        arguments.fragments = fragments.toTypedArray() + arguments.fragments
        arguments.fragmentRefines = fragmentRefines.toTypedArray() + arguments.fragmentRefines
        arguments.fragmentSources = fragmentSources.toTypedArray() + arguments.fragmentSources
        arguments.fragmentDependencies = fragmentDependencies.toTypedArray() + arguments.fragmentDependencies
        arguments.fragmentFriendDependencies = fragmentFriendDependencies.toTypedArray() + arguments.fragmentFriendDependencies
        arguments.commonSources = commonSources.toTypedArray() + arguments.commonSources
        arguments.separateKmpCompilationScheme = separateKmpCompilationScheme || arguments.separateKmpCompilationScheme
        arguments.useMetadataOnIncrementalClasspath = useMetadataOnIncrementalClasspath || arguments.useMetadataOnIncrementalClasspath
        arguments.destinationAsFile = destination
        arguments.freeArgs += sources.map { it.absolutePath }
        return arguments
    }

    companion object {
        const val serialVersionUID: Long = 1L
    }
}

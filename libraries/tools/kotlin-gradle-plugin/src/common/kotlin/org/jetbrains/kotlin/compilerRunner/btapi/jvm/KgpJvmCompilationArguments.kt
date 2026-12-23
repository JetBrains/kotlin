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
import java.io.File

/**
 * Inputs of a Kotlin/JVM compilation via the Build Tools API.
 */
internal class KgpJvmCompilationArguments(
    val destination: File,
) : KgpCompilationArguments {
    val compilerArguments = KgpJvmCompilerArgumentsBuilder()

    var sources: List<File> = emptyList()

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

        arguments.destinationAsFile = destination
        arguments.freeArgs += sources.map { it.absolutePath }
        return arguments
    }

    companion object {
        const val serialVersionUID: Long = 1L
    }
}

/**
 * Kotlin compiler arguments without a Build Tools API key (KT-93065 Build tools API is missing a way to configure some KMP compiler arguments)
 *
 * The Build Tools API accepts them only as command-line arguments, so [recordTo] records them before the free compiler arguments.
 */
internal class KgpNonBtaArguments {
    // TODO: KT-62905 use API available since 2.3.20 for plugin options
    var pluginOptions: List<String> = emptyList()
    var pluginClasspaths: List<String> = emptyList()

    var multiPlatform: Boolean = false
    var fragments: List<String> = emptyList()
    var fragmentRefines: List<String> = emptyList()
    var fragmentSources: List<String> = emptyList()
    var fragmentDependencies: List<String> = emptyList()
    var fragmentFriendDependencies: List<String> = emptyList()
    var commonSources: List<String> = emptyList()
    var separateKmpCompilationScheme: Boolean = false
    var useMetadataOnIncrementalClasspath: Boolean = false

    fun recordTo(arguments: KgpJvmCompilationArguments) {
        val compilerArguments = arguments.compilerArguments
        compilerArguments.replaceCommandLineArguments(toArgumentStrings() + compilerArguments.commandLineArguments)
    }

    /**
     * Mapped manually until the Build Tools API supports these arguments. Each value is passed as a separate argument:
     * the compiler merges array values of an argument passed several times at once.
     */
    private fun toArgumentStrings(): List<String> = buildList {
        if (multiPlatform) add("-Xmulti-platform")
        pluginOptions.forEach { add("-P"); add(it) }
        pluginClasspaths.forEach { add("-Xplugin=$it") }
        fragments.forEach { add("-Xfragments=$it") }
        fragmentRefines.forEach { add("-Xfragment-refines=$it") }
        fragmentSources.forEach { add("-Xfragment-sources=$it") }
        fragmentDependencies.forEach { add("-Xfragment-dependency=$it") }
        fragmentFriendDependencies.forEach { add("-Xfragment-friend-dependency=$it") }
        commonSources.forEach { add("-Xcommon-sources=$it") }
        if (separateKmpCompilationScheme) add("-Xseparate-kmp-compilation")
        if (useMetadataOnIncrementalClasspath) add("-Xuse-metadata-on-incremental-classpath")
    }
}

internal var K2JVMCompilerArguments.destinationAsFile: File
    get() = File(destination!!)
    set(value) {
        destination = value.absolutePath
    }

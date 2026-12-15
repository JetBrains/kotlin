/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.extensions

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.extensions.ExtensionPointDescriptor
import org.jetbrains.kotlin.jvm.environment.JvmCompilationEnvironment
import java.nio.file.Path

// Replaces PSI-specific CollectAdditionalSourcesExtension
abstract class CollectAdditionalSourceFilesExtension {
    companion object : ExtensionPointDescriptor<CollectAdditionalSourceFilesExtension>(
        "org.jetbrains.kotlin.fir.collectAdditionalSourceFilesExtension",
        CollectAdditionalSourceFilesExtension::class.java
    )

    /**
     * Checks whether [collectSources] should be called
     * @param configuration compiler configuration
     * @return true if [collectSources] should be called
     */
    abstract fun isApplicable(configuration: CompilerConfiguration): Boolean

    /**
     * Process sources potentially converting, adding, or removing initial ones
     * @param input what the extension can use from the compilation: its configuration, classpath and source lookup
     * @param sources sources to process
     * @return processed sources
     */
    abstract fun collectSources(input: AdditionalSourceFilesInput, sources: Iterable<KtSourceFile>): Iterable<KtSourceFile>
}

interface AdditionalSourceFilesInput {
    val configuration: CompilerConfiguration

    val compilationEnvironment: JvmCompilationEnvironment

    fun updateClasspath(classpath: List<Path>)

    fun findSourceFile(file: Path): KtSourceFile?
}

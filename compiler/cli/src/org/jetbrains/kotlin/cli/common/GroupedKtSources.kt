/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common

import com.intellij.ide.highlighter.JavaFileType
import com.intellij.util.containers.CollectionFactory
import org.jetbrains.kotlin.KtIoFileSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.jvm.compiler.JvmClasspathEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.allSourceFilesSequence
import org.jetbrains.kotlin.cli.jvm.compiler.getSourceRootsCheckingForDuplicates
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.dontSortSourceFiles
import org.jetbrains.kotlin.extensions.KotlinSourceFileExtensionsProvider
import org.jetbrains.kotlin.fir.extensions.AdditionalSourceFilesInput
import org.jetbrains.kotlin.fir.extensions.CollectAdditionalSourceFilesExtension
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.jvm.environment.JvmCompilationEnvironment
import org.jetbrains.kotlin.utils.FileUtilKt
import java.io.File
import java.nio.file.Path
import java.util.*
import kotlin.io.path.isRegularFile

data class GroupedKtSources(
    val platformSources: Collection<KtSourceFile>,
    val commonSources: Collection<KtSourceFile>,
    val sourcesByModuleName: Map<String, Set<KtSourceFile>>,
) {
    fun isEmpty(): Boolean {
        return platformSources.isEmpty() && commonSources.isEmpty()
    }

    fun isCommonSource(file: KtSourceFile): Boolean {
        return file in commonSources
    }

    fun fileBelongsToModule(file: KtSourceFile, moduleName: String): Boolean {
        return sourcesByModuleName[moduleName]?.contains(file) == true
    }

    companion object {
        val EMPTY = GroupedKtSources(emptyList(), emptyList(), emptyMap())
    }
}

val GroupedKtSources.allFiles: List<KtSourceFile>
    get() = platformSources + commonSources

private val ktSourceFileComparator = Comparator<KtSourceFile> { o1, o2 ->
    val path1 = o1.path ?: error("Expected a file with a well-defined path")
    val path2 = o2.path ?: error("Expected a file with a well-defined path")
    path1.compareTo(path2)
}

/**
 * Collects the Kotlin sources of the compilation from the source roots in [compilerConfiguration].
 */
fun collectSources(compilerConfiguration: CompilerConfiguration, projectEnvironment: VfsBasedProjectEnvironment): GroupedKtSources =
    collectSources(
        compilerConfiguration,
        additionalSourceFilesInput = { projectEnvironment.additionalSourceFilesInput(compilerConfiguration) },
        projectEnvironment = { projectEnvironment },
    )

/**
 * The tree-based parse kinds request [additionalSourceFilesInput] only if a [CollectAdditionalSourceFilesExtension] applies to a
 * non-`.kt` source. The PSI parse kind builds the extension input from [projectEnvironment].
 */
fun collectSources(
    compilerConfiguration: CompilerConfiguration,
    additionalSourceFilesInput: () -> AdditionalSourceFilesInput,
    projectEnvironment: () -> VfsBasedProjectEnvironment,
): GroupedKtSources {
    return when {
        compilerConfiguration.parseTreeKind.isPsi -> CliPsiSupport.instance.collectSources(compilerConfiguration, projectEnvironment())
        else -> compilerConfiguration.collectIoFileSources(additionalSourceFilesInput)
    }
}

private fun CompilerConfiguration.collectIoFileSources(additionalSourceFilesInput: () -> AdditionalSourceFilesInput): GroupedKtSources {
    // Discovering script definitions can be expensive.
    val kotlinFileExtensions by lazy {
        CollectionFactory.createFilePathSet().apply {
            add(KotlinFileType.EXTENSION)
            add(KotlinFileType.SCRIPT_EXTENSION)
            for (provider in getCompilerExtensions(KotlinSourceFileExtensionsProvider)) {
                addAll(provider.getKotlinSourceFileExtensions())
            }
        }
    }

    return collectSourceFiles(
        findFile = { file -> file.absoluteFile.normalize().takeIf { it.exists() } },
        extension = { it.extension },
        isFile = { it.isFile },
        path = { FileUtilKt.toSystemIndependentName(it.path) },
        isKotlinFile = { it.extension in kotlinFileExtensions },
        createSourceFile = ::KtIoFileSourceFile,
        applyExtensions = { applyFirProcessSourcesExtension(this, additionalSourceFilesInput, it) },
    )
}

fun VfsBasedProjectEnvironment.additionalSourceFilesInput(configuration: CompilerConfiguration): AdditionalSourceFilesInput =
    CliAdditionalSourceFilesInput(configuration, this)

fun JvmClasspathEnvironment.additionalSourceFilesInput(configuration: CompilerConfiguration): AdditionalSourceFilesInput {
    check(!configuration.parseTreeKind.isPsi) { "The PSI parse kind looks up sources through the project environment" }
    return IoFileAdditionalSourceFilesInput(configuration, this)
}

private class CliAdditionalSourceFilesInput(
    override val configuration: CompilerConfiguration,
    private val projectEnvironment: VfsBasedProjectEnvironment,
) : AdditionalSourceFilesInput {
    private val isPsi = configuration.parseTreeKind.isPsi

    override val compilationEnvironment: JvmCompilationEnvironment
        get() = projectEnvironment

    override fun updateClasspath(classpath: List<Path>) {
        projectEnvironment.classpathEnvironment?.updateClasspath(classpath.map { JvmClasspathRoot(it.toFile()) })
    }

    override fun findSourceFile(file: Path): KtSourceFile? =
        if (isPsi) CliPsiSupport.instance.findSourceFile(projectEnvironment, file.toFile())
        else findIoSourceFile(file)
}

private class IoFileAdditionalSourceFilesInput(
    override val configuration: CompilerConfiguration,
    private val classpathEnvironment: JvmClasspathEnvironment,
) : AdditionalSourceFilesInput {
    override val compilationEnvironment: JvmCompilationEnvironment
        get() = classpathEnvironment

    override fun updateClasspath(classpath: List<Path>) {
        classpathEnvironment.updateClasspath(classpath.map { JvmClasspathRoot(it.toFile()) })
    }

    override fun findSourceFile(file: Path): KtSourceFile? = findIoSourceFile(file)
}

private fun findIoSourceFile(file: Path): KtSourceFile? =
    file.toAbsolutePath().normalize().takeIf { it.isRegularFile() }?.let { KtIoFileSourceFile(it.toFile()) }

/**
 * The filter excludes Java and rejected files, and [applyExtensions] runs only for the accepted non-`.kt` sources.
 */
fun <F> CompilerConfiguration.collectSourceFiles(
    findFile: (File) -> F?,
    extension: (F) -> String?,
    isFile: (F) -> Boolean,
    path: (F) -> String,
    isKotlinFile: (F) -> Boolean,
    createSourceFile: (F) -> KtSourceFile,
    applyExtensions: (List<KtSourceFile>) -> Iterable<KtSourceFile>,
): GroupedKtSources {
    fun createSet(): MutableSet<KtSourceFile> = if (dontSortSourceFiles) {
        mutableSetOf()
    } else {
        TreeSet(ktSourceFileComparator)
    }

    val platformSources = createSet()
    val commonSources = createSet()
    val sourcesByModuleName = mutableMapOf<String, MutableSet<KtSourceFile>>()

    getSourceRootsCheckingForDuplicates(this)
        .allSourceFilesSequence(
            this,
            findVirtualFile = findFile,
            filter = { file, isExplicit ->
                when (extension(file)) {
                    JavaFileType.DEFAULT_EXTENSION -> false
                    KotlinFileType.EXTENSION -> true
                    else -> {
                        if (isFile(file)) {
                            val isKotlin = isKotlinFile(file)
                            if (isExplicit && !isKotlin) {
                                report(CliDiagnostics.ROOTS_RESOLUTION_ERROR, "Source entry is not a Kotlin file: ${path(file)}")
                            }
                            isKotlin
                        } else false
                    }
                }
            },
            convertToSourceFiles = {
                val sources = listOf(createSourceFile(it))
                if (extension(it) == KotlinFileType.EXTENSION) sources
                else {
                    applyExtensions(sources)
                }
            }
        ).forEach { fileInfo ->
            fileInfo.sourceFiles.forEach { file ->
                if (fileInfo.isCommon) commonSources.add(file)
                else platformSources.add(file)

                fileInfo.moduleName?.let {
                    sourcesByModuleName.getOrPut(it) { mutableSetOf() }.add(file)
                }
            }
        }

    return GroupedKtSources(platformSources, commonSources, sourcesByModuleName)
}

/**
 * Passes [sources] through each applicable [CollectAdditionalSourceFilesExtension] in turn; [input] is requested only if an extension
 * applies.
 */
fun applyFirProcessSourcesExtension(
    configuration: CompilerConfiguration,
    input: () -> AdditionalSourceFilesInput,
    sources: Iterable<KtSourceFile>,
): Iterable<KtSourceFile> {
    val extensions = configuration.getCompilerExtensions(CollectAdditionalSourceFilesExtension).filter { it.isApplicable(configuration) }
    if (extensions.isEmpty()) return sources
    val extensionInput = input()
    return extensions.fold(sources) { res, ext -> ext.collectSources(extensionInput, res) }
}

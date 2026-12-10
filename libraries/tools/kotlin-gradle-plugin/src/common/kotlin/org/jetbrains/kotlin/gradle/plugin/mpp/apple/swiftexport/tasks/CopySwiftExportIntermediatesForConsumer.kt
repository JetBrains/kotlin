/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.file.*
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.*
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.SerializationTools
import org.jetbrains.kotlin.gradle.utils.getFile
import org.jetbrains.kotlin.gradle.utils.isParentOf
import org.jetbrains.kotlin.gradle.utils.resolveInside
import java.io.File
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.Files
import javax.inject.Inject

@DisableCachingByDefault(because = "This task only copies files")
internal abstract class CopySwiftExportIntermediatesForConsumer @Inject constructor(
    objectFactory: ObjectFactory,
    projectLayout: ProjectLayout,
    providerFactory: ProviderFactory,
) : DefaultTask() {

    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val includes: ConfigurableFileCollection

    @get:Input
    abstract val libraryName: Property<String>

    /**
     * Xcode's products directory. Not an input: Xcode writes there too, and the task's outputs are [copiedFiles] and
     * [copiedFilesList].
     */
    @get:Internal
    val builtProductsDirectory: DirectoryProperty = objectFactory.directoryProperty().convention(
        projectLayout.dir(providerFactory.environmentVariable("BUILT_PRODUCTS_DIR").map {
            File(it)
        })
    )

    @get:InputFile
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val library: RegularFileProperty

    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val interfaces: ConfigurableFileCollection = objectFactory.fileCollection()

    @get:Input
    val filterInterfacesToOwnModules: Property<Boolean> = objectFactory.property(Boolean::class.java).convention(false)

    @get:InputFile
    @get:NormalizeLineEndings
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val swiftModulesFile: RegularFileProperty

    /**
     * The files the task writes into [builtProductsDirectory]. Computed from the inputs: Gradle reads a task's
     * outputs only after its producers ran, so the inputs exist by then.
     */
    @get:OutputFiles
    internal val copiedFiles: List<File>
        get() = copies().map { it.second }

    /**
     * Lists the files the last run copied, relative to [builtProductsDirectory], so that the next run deletes the ones
     * it no longer copies, like the library and the `.swiftmodule` of a renamed module.
     *
     * Kept in the products directory rather than in `build`: `gradle clean` doesn't delete the copied files, so it must
     * not lose the list either. The name contains the task path, as tasks of several projects may copy here.
     */
    @get:OutputFile
    internal val copiedFilesList: Provider<RegularFile> =
        builtProductsDirectory.file(".kotlin-swift-export${path.replace(':', '-')}")

    fun addInterface(swiftInterface: Provider<File>) {
        interfaces.from(swiftInterface)
    }

    @TaskAction
    fun copy() {
        val productsDirectory = builtProductsDirectory.getFile()
        val copies = copies()
        val copiedPaths = copies.map { (_, destination) ->
            destination.relativeTo(productsDirectory).invariantSeparatorsPath
        }
        val copiedFilesList = copiedFilesList.getFile()

        // Delete first, or on APFS `SHARED.swiftmodule` would be copied into the old `Shared.swiftmodule`
        removeFilesNoLongerCopied(productsDirectory, copiedFilesList, copiedPaths.toSet())
        copies.forEach { (source, destination) -> source.copyTo(destination, overwrite = true) }
        copiedFilesList.writeText(copiedPaths.joinToString(separator = "\n"))
    }

    private fun removeFilesNoLongerCopied(productsDirectory: File, copiedFilesList: File, copiedPaths: Set<String>) {
        if (!copiedFilesList.isFile) return
        val noLongerCopied = copiedFilesList.readLines().filter { it.isNotEmpty() && it !in copiedPaths }
        for (relativePath in noLongerCopied) {
            // Anything can write to Xcode's directory, so don't trust the paths in the list
            val file = productsDirectory.resolveInside(relativePath)
            // A failed deletion fails the task before the list is rewritten, so the next run tries again
            try {
                Files.deleteIfExists(file.toPath())
                // Also delete the directories this empties, like the old `.swiftmodule`
                var directory = file.parentFile
                while (productsDirectory.isParentOf(directory, strict = true)) {
                    Files.deleteIfExists(directory.toPath())
                    directory = directory.parentFile
                }
            } catch (e: DirectoryNotEmptyException) {
                logger.info("Keeping '${e.file}' after deleting '$relativePath': something else still has files there")
            }
        }
    }

    /** Source to destination, for every file the task copies. */
    private fun copies(): List<Pair<File, File>> {
        val destination = builtProductsDirectory.getFile()
        val ownModules = ownSwiftModuleNames()

        fun FileCollection.filesWithRelativePaths() = files.asSequence().flatMap { root ->
            root.walkTopDown().filter { it.isFile }.map { it to it.relativeTo(root) }
        }

        val interfaces = interfaces.filesWithRelativePaths().filter { (_, relative) ->
            ownModules == null || ownModules.any { relative.startsWith("$it.swiftmodule") }
        }
        val copied = (interfaces + includes.filesWithRelativePaths()).map { (file, relative) -> file to destination.resolve(relative) }
        return listOf(library.getFile() to destination.resolve(libraryName.get())) + copied
    }

    private fun ownSwiftModuleNames(): List<String>? {
        if (!filterInterfacesToOwnModules.get()) return null
        val modulesFile = swiftModulesFile.orNull?.asFile
            ?: error("swiftModulesFile must be set when filterInterfacesToOwnModules is enabled")
        return SerializationTools.readFromJson(modulesFile.readText(), baseDirectory = modulesFile.parentFile).modules.map { it.name }
    }
}

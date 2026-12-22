/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.framework.services.libraries

import org.jetbrains.kotlin.cli.common.arguments.K2MetadataCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.metadata.builtins.BuiltInsBinaryVersion
import org.jetbrains.kotlin.serialization.deserialization.METADATA_FILE_EXTENSION
import org.jetbrains.kotlin.test.MockLibraryUtil
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.*

/**
 * Adds legacy common metadata (`.kotlin_metadata` files) to a compiled JVM library.
 *
 * Some published JVM libraries bundle the content of a legacy common metadata JAR, such as `kotlin-stdlib-common`. Their JARs contain
 * `.kotlin_metadata` files with common declarations next to the class files. Some tests need to add legacy common metadata to the JARs of
 * their libraries to cover this structure. The JVM compiler cannot produce such a JAR, so the common declarations are compiled separately
 * with the metadata compiler and then added to the library's JAR.
 *
 * @see TestModuleCompiler.Directives.LIBRARY_LEGACY_COMMON_METADATA
 */
internal object LegacyCommonMetadataEmbedder {
    /**
     * Compiles the common sources in [sourcesDirectory] to `.kotlin_metadata` files in [outputDirectory], and adds these files to the JAR
     * [library].
     */
    fun embed(library: Path, sourcesDirectory: Path, outputDirectory: Path) {
        require(library.extension == "jar") {
            "Legacy common metadata can only be embedded in a JAR, but the library is `${library.name}`."
        }

        val metadataFiles = compileMetadataFiles(sourcesDirectory, outputDirectory, moduleName = "${library.nameWithoutExtension}-common")
        addFilesToJar(library, metadataFiles, outputDirectory)
    }

    private fun compileMetadataFiles(sourcesDirectory: Path, outputDirectory: Path, moduleName: String): List<Path> {
        val arguments = buildList {
            sourcesDirectory.walk().mapTo(this) { it.absolutePathString() }
            add(K2MetadataCompilerArguments::legacyMetadataJar.cliArgument)

            // By default, the compiler writes the metadata version of the language version to the `.kotlin_metadata` files. However, the
            // decompiler expects a `BuiltInsBinaryVersion` and ignores the declarations of files with an incompatible version.
            add(K2MetadataCompilerArguments::metadataVersion.cliArgument(BuiltInsBinaryVersion.INSTANCE.toString()))

            add(K2MetadataCompilerArguments::destination.cliArgument); add(outputDirectory.absolutePathString())
            add(K2MetadataCompilerArguments::moduleName.cliArgument); add(moduleName)
            add(K2MetadataCompilerArguments::classpath.cliArgument); add(ForTestCompileRuntime.stdlibCommonForTests().absolutePath)
        }
        MockLibraryUtil.runMetadataCompiler(arguments)

        val metadataFiles = outputDirectory.walk().filter { it.extension == METADATA_FILE_EXTENSION }.toList()
        check(metadataFiles.isNotEmpty()) { "The metadata compiler didn't produce any `.$METADATA_FILE_EXTENSION` files." }
        return metadataFiles
    }

    /**
     * Adds [files] to the JAR [library]. The path of each file in the JAR is its path relative to [baseDirectory].
     */
    private fun addFilesToJar(library: Path, files: List<Path>, baseDirectory: Path) {
        // `JarOutputStream` cannot append to an existing archive, so the produced JAR is reopened as a zip file system instead.
        FileSystems.newFileSystem(URI.create("jar:${library.toUri()}"), emptyMap<String, Any>()).use { jarFileSystem ->
            for (file in files) {
                val target = jarFileSystem.getPath("/").resolve(file.relativeTo(baseDirectory).invariantSeparatorsPathString)
                target.parent?.createDirectories()
                file.copyTo(target)
            }
        }
    }
}

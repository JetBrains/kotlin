/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import kotlinx.metadata.klib.KlibMetadataVersion
import kotlinx.metadata.klib.KlibModuleMetadata
import kotlinx.metadata.klib.KlibModuleMetadata.MetadataLibraryProvider
import org.jetbrains.kotlin.ir.backend.js.moduleName
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCInteropArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCase.NoTestRunnerExtras
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCompilerArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.CompilationToolException
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.ExecutableCompilation
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.ExistingDependency
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact.KLIB
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult.Companion.assertSuccess
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult.CompilationToolFailure
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.CacheMode
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeTargets
import org.jetbrains.kotlin.library.KlibConstants.KLIB_DEFAULT_COMPONENT_NAME
import org.jetbrains.kotlin.library.KlibFormat
import org.jetbrains.kotlin.library.SerializedMetadata
import org.jetbrains.kotlin.library.components.KlibMetadataConstants.KLIB_METADATA_FOLDER_NAME
import org.jetbrains.kotlin.library.components.metadata
import org.jetbrains.kotlin.library.impl.BuiltInsPlatform
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.library.writer.KlibWriter
import org.jetbrains.kotlin.library.writer.includeMetadata
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.test.util.convertLineSeparators
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.fail
import java.io.File
import java.nio.file.Files.createTempDirectory
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.absolutePathString
import kotlin.io.path.copyToRecursively
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.metadata.KmAnnotation
import kotlin.test.assertContains
import kotlin.test.assertIs

@Tag("cinterop")
class CInteropDeserializationTest : AbstractNativeSimpleTest() {
    @Test
    @TestMetadata("unbound-symbol-in-annotation")
    fun `Deserialization of C-interop declaration with unbound symbol in annotation (KT-89401)`() {
        val cinteropKlibDir = compileToCInteropLibrary {
            """
                language = C
                ---
                typedef struct {
                  int x;
                  int y;
                } Point;
            """.trimIndent()
        }

        val mainKlibDir = compileToRegularLibrary(cinteropKlibDir) {
            """
                @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

                fun test(point: cinterop_lib.Point?) {
                    println(point)
                } 

                fun main() {
                    test(null)
                    println("All good!")
                }
            """.trimIndent()
        }

        cinteropKlibDir.patchKlibModuleMetadata { moduleMetadata ->
            // Add some non-existing annotation:
            moduleMetadata.fragments.single().classes.forEach { clazz ->
                clazz.annotations += KmAnnotation("kotlinx/rpc/protobuf/internal/shim/InternalNativeProtobufApi", emptyMap())
            }
        }

        val output = generateExecutable(includedLibrary = mainKlibDir, cinteropKlibDir)
        assertIs<CompilationToolFailure>(output)

        // TODO: replace with `assertEquals` once KT-92298 is fixed: partial linkage errors are
        //  followed by "failed to build cache … null" with suggestion to disable IC
        assertContains(output.loggedData.toolOutput.trimIndent(),
            """
error: <cinterop_lib.def> @ CTypeDefinitions: Constructor 'InternalNativeProtobufApi.<init>' can not be called: No constructor found for symbol '/InternalNativeProtobufApi.<init>|?'
error: <cinterop_lib.def> @ CTypeDefinitions: Unusable annotation 'InternalNativeProtobufApi.<init>' has been removed from class 'Point'
error: <cinterop_lib.def> @ CTypeDefinitions: Unusable annotation 'InternalNativeProtobufApi.<init>' has been removed from companion object 'Point.Companion'
        """.trimIndent())
    }

    @Test
    fun `Same C struct in two C-interop libraries (KT-89825)`() {
        // KT-81760: inconsistent handling of clashing declarations on Linux
        val target = testRunSettings.get<KotlinNativeTargets>().testTarget.family
        Assumptions.assumeFalse(target == Family.LINUX &&
                    testRunSettings.get<CacheMode>().useIncrementalCompilation
        )

        val firstKlibDir = compileToCInteropLibrary("first", ["-pkg", "cinterop"]) {
            """
                language = C
                ---
                typedef struct RustBuffer { long long len; } RustBuffer;
                static RustBuffer first_alloc(long long len) {
                    RustBuffer b = { len }; 
                    return b; 
                }
            """.trimIndent()
        }
        val secondKlibDir = compileToCInteropLibrary("second", ["-pkg", "cinterop"]) {
            """
                language = C
                ---
                typedef struct RustBuffer { long long len; } RustBuffer;
                static RustBuffer second_alloc(long long len) {
                    RustBuffer b = { len }; 
                    return b; 
                }
            """.trimIndent()
        }

        val mainKlibDir = compileToRegularLibrary(firstKlibDir, secondKlibDir) {
            """
                @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

                import kotlinx.cinterop.useContents

                fun main() {
                    cinterop.first_alloc(1).useContents { len }
                    cinterop.second_alloc(2).useContents { len }
                }
            """.trimIndent()
        }

        generateExecutable(includedLibrary = mainKlibDir, firstKlibDir, secondKlibDir).assertSuccess()
    }

    @Test
    fun `Same C enum in two C-interop libraries (KT-89825)`() {
        // KT-81760: inconsistent handling of clashing declarations on Linux
        val target = testRunSettings.get<KotlinNativeTargets>().testTarget.family
        Assumptions.assumeFalse(target == Family.LINUX &&
                    testRunSettings.get<CacheMode>().useIncrementalCompilation
        )

        val firstKlibDir = compileToCInteropLibrary("first", ["-pkg", "cinterop"]) {
            """
                language = C
                ---
                enum Color { RED, GREEN };
                static int first_color_ordinal(enum Color color) { return (int)color; }
            """.trimIndent()
        }
        val secondKlibDir = compileToCInteropLibrary("second", ["-pkg", "cinterop"]) {
            """
                language = C
                ---
                enum Color { RED, GREEN };
                static int second_color_ordinal(enum Color color) { return (int)color; }
            """.trimIndent()
        }

        val mainKlibDir = compileToRegularLibrary(firstKlibDir, secondKlibDir) {
            """
                @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

                fun main() {
                    cinterop.first_color_ordinal(cinterop.Color.RED)
                    cinterop.second_color_ordinal(cinterop.Color.GREEN)
                }
            """.trimIndent()
        }

        generateExecutable(includedLibrary = mainKlibDir, firstKlibDir, secondKlibDir).assertSuccess()
    }

    private inline fun compileToCInteropLibrary(
        name: String = "cinterop_lib",
        cinteropArgs: List<String> = [],
        defFileContents: () -> String,
    ): Path {
        val defFile = sourcesDir.resolve("$name.def").apply { writeText(defFileContents()) }

        val libraryDir = cinteropToLibrary(
            defFile,
            outputDir = buildDir,
            TestCInteropArgs(["-nopack"] + cinteropArgs)
        ).assertSuccess().resultingArtifact.klibFile

        assertTrue(libraryDir.isDirectory)

        return libraryDir.toPath()
    }

    private fun compileToRegularLibrary(vararg dependencies: Path, sourceFileContents: () -> String): Path {
        val sourceFile = sourcesDir.resolve("regular_lib.kt").apply { writeText(sourceFileContents()) }

        val libraryDir = compileLibrary(
            settings = testRunSettings,
            source = sourceFile,
            freeCompilerArgs = buildList {
                for (dependency in dependencies) {
                    this += "-l"
                    this += dependency.absolutePathString()
                }
            },
            packed = false,
        ).assertSuccess().resultingArtifact.klibFile

        assertTrue(libraryDir.isDirectory)

        return libraryDir.toPath()
    }

    private fun generateExecutable(includedLibrary: Path, vararg dependencies: Path) = ExecutableCompilation(
        settings = testRunSettings,
        freeCompilerArgs = TestCompilerArgs.EMPTY,
        sourceModules = emptyList(),
        extras = NoTestRunnerExtras("main"),
        dependencies = buildList {
            this += ExistingDependency(KLIB(includedLibrary.toFile()), IncludedLibrary)
            for (dependency in dependencies) {
                this += ExistingDependency(KLIB(dependency.toFile()), Library)
            }
        },
        expectedArtifact = getExecutableArtifact(),
    ).result

    private val sourcesDir: File
        get() = buildDir.resolve("sources").apply { mkdirs() }

    @OptIn(ExperimentalPathApi::class)
    private inline fun Path.patchKlibModuleMetadata(block: (KlibModuleMetadata) -> Unit) {
        assertTrue(isDirectory())

        val backupDir = createTempDirectory("klib-patching")
        copyToRecursively(backupDir, followLinks = false, overwrite = false)
        backupDir.resolve("$KLIB_DEFAULT_COMPONENT_NAME/$KLIB_METADATA_FOLDER_NAME").deleteRecursively() // Don't back up the metadata.

        val library = KlibLoader { libraryPaths(this@patchKlibModuleMetadata) }.load().librariesStdlibFirst.single()
        val metadataComponent = library.metadata

        val moduleMetadata = KlibModuleMetadata.readStrict(
            object : MetadataLibraryProvider {
                override val moduleHeaderData get() = metadataComponent.moduleHeaderData
                override val packageFqNames: Set<String> = metadataComponent.getPackageNames()
                override val metadataVersion get() = KlibMetadataVersion.LATEST_STABLE_SUPPORTED
                override fun packageMetadataParts(fqName: String) = metadataComponent.getPackageFragmentNames(fqName)
                override fun packageMetadata(fqName: String, partName: String) = metadataComponent.getPackageFragment(fqName, partName)
            }
        )

        block(moduleMetadata)

        val serializedMetadata = moduleMetadata.write()

        KlibWriter {
            format(KlibFormat.Directory)
            includeMetadata(
                SerializedMetadata(
                    serializedMetadata.header,
                    serializedMetadata.fragments,
                    serializedMetadata.fragmentNames,
                    serializedMetadata.metadataVersion.toArray(),
                )
            )
            // We have to have manifest {} block here because the KlibWriter requires it by design.
            // But the manifest will anyway be rewritten with the original copy.
            manifest {
                moduleName(library.moduleName)
                versions(library.versions)
                platformAndTargets(BuiltInsPlatform.NATIVE)
            }
        }.writeTo(this) // Overwrite the existing library.

        // Overwrite everything from the backup except for metadata:
        resolve(KLIB_DEFAULT_COMPONENT_NAME).listDirectoryEntries().forEach {
            if (it.name != KLIB_METADATA_FOLDER_NAME) it.deleteRecursively()
        }
        backupDir.copyToRecursively(this, followLinks = false, overwrite = false)
    }
}

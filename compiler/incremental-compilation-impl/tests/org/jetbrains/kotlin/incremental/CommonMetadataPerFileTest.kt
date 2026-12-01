/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental

import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.js.K2JSCompiler
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.components.ICJvmCommonMetadataTracker
import org.jetbrains.kotlin.incremental.js.IncrementalResultsConsumer
import org.jetbrains.kotlin.incremental.js.KmpIncrementalResultsConsumer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * The common metadata of a source file must hold only that file's strings.
 *
 * A string table shared across files made each file's metadata embed the strings of all files serialized before it,
 * so the cached fragment grew quadratically and overflowed `metadata.tab` in large modules.
 */
class CommonMetadataPerFileTest {

    @Test
    fun testJvmCommonMetadataHoldsOnlyItsOwnFileStrings(@TempDir tempDir: File) {
        val sources = writeSources(tempDir)
        val tracker = ICJvmCommonMetadataTrackerImpl()
        val services = Services.Builder().register(ICJvmCommonMetadataTracker::class.java, tracker).build()

        compile(K2JVMCompiler(), services) {
            fragmentArguments(sources) + listOf(
                "-module-name", "test",
                "-Xuse-metadata-on-incremental-classpath",
                "-Xenable-incremental-compilation",
                "-no-stdlib",
                "-classpath", ForTestCompileRuntime.runtimeJarForTests().absolutePath,
                "-d", tempDir.resolve("out").path,
            )
        }

        assertOnlyOwnStrings(tracker.commonMetadataByModule.getValue(COMMON), sources)
    }

    @Test
    fun testJsCommonMetadataHoldsOnlyItsOwnFileStrings(@TempDir tempDir: File) {
        val sources = writeSources(tempDir)
        val consumer = KmpIncrementalResultsConsumer()
        val services = Services.Builder().register(IncrementalResultsConsumer::class.java, consumer).build()

        compile(K2JSCompiler(), services) {
            fragmentArguments(sources) + listOf(
                "-Xenable-incremental-compilation",
                "-Xir-produce-klib-dir",
                "-libraries", ForTestCompileRuntime.stdlibJs().absolutePath,
                "-ir-output-name", "test",
                "-ir-output-dir", tempDir.resolve("out").path,
            )
        }

        assertOnlyOwnStrings(consumer.commonMetadata.getValue(COMMON), sources)
    }

    private class Sources(val first: File, val second: File, val platform: File)

    // canonical, as the compiler reports canonical paths (e.g. `/private/var` on macOS)
    private fun writeSources(tempDir: File): Sources = tempDir.canonicalFile.let { dir ->
        Sources(
            first = dir.resolve("common/first.kt").apply { parentFile.mkdirs(); writeText("class $FIRST_ONLY") },
            second = dir.resolve("common/second.kt").apply { writeText("class $SECOND_ONLY") },
            platform = dir.resolve("platform/platform.kt").apply { parentFile.mkdirs(); writeText("class Platform") },
        )
    }

    private fun fragmentArguments(sources: Sources): List<String> = listOf(
        "-Xmulti-platform",
        "-Xfragments=$COMMON,$PLATFORM",
        "-Xfragment-refines=$PLATFORM:$COMMON",
        "-Xfragment-sources=$COMMON:${sources.first.path},$COMMON:${sources.second.path},$PLATFORM:${sources.platform.path}",
        sources.first.path, sources.second.path, sources.platform.path,
    )

    private fun <A : CommonCompilerArguments> compile(compiler: CLICompiler<A>, services: Services, arguments: () -> List<String>) {
        val messageCollector = MessageCollectorImpl()
        val exitCode = compiler.exec(messageCollector, services, compiler.createArguments().also {
            compiler.parseArguments(arguments().toTypedArray(), it)
        })
        assertEquals(ExitCode.OK, exitCode, messageCollector.toString())
    }

    private fun assertOnlyOwnStrings(metadata: Map<File, ByteArray>, sources: Sources) {
        assertEquals(setOf(sources.first, sources.second), metadata.keys)
        assertFalse(metadata.getValue(sources.second).contains(FIRST_ONLY), "second.kt's metadata holds first.kt's strings")
        assertFalse(metadata.getValue(sources.first).contains(SECOND_ONLY), "first.kt's metadata holds second.kt's strings")
    }

    private fun ByteArray.contains(string: String): Boolean = String(this, Charsets.ISO_8859_1).contains(string)

    private companion object {
        const val COMMON = "common"
        const val PLATFORM = "platform"
        const val FIRST_ONLY = "OnlyInFirstFile"
        const val SECOND_ONLY = "OnlyInSecondFile"
    }
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.backend.jvm.extensions.ClassGenerator
import org.jetbrains.kotlin.backend.jvm.extensions.ClassGeneratorExtension
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.pipeline.ArgumentsPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCodegenPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmConfigurationPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFir2IrPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmLoweringsPipelinePhase
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.jetbrains.kotlin.util.PerformanceManagerImpl
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText

/**
 * With several backend threads, a failure in a codegen task does not leave the threads of the codegen pool alive (KT-93075).
 * The failure comes from a [ClassGeneratorExtension], which runs on the thread that generates the class.
 */
class ParallelCodegenFailureTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun codegenThreadsTerminateWhenCodegenFails() {
        val sources = listOf("A", "B").map { name -> tempDir.resolve("$name.kt").apply { writeText("class $name") } }
        val codegenThreads = ConcurrentHashMap.newKeySet<Thread>()
        val failingExtension = object : ClassGeneratorExtension {
            override fun generateClass(generator: ClassGenerator, declaration: IrClass?): ClassGenerator {
                codegenThreads.add(Thread.currentThread())
                throw CodegenTaskFailure()
            }
        }

        val disposable = Disposer.newDisposable("ParallelCodegenFailureTest")
        try {
            val arguments = K2JVMCompilerArguments().apply {
                freeArgs = sources.map { it.toString() }
                destination = tempDir.resolve("out").toString()
                classpath = ForTestCompileRuntime.runtimeJarForTests().path
                noStdlib = true
                noReflect = true
                backendThreads = "2"
            }
            val input = ArgumentsPipelineArtifact(
                arguments,
                Services.EMPTY,
                disposable,
                GroupingMessageCollector(MessageCollector.NONE, false, false),
                PerformanceManagerImpl(JvmPlatforms.defaultJvmPlatform, "ParallelCodegenFailureTest"),
            )
            val configured = JvmConfigurationPipelinePhase.executePhase(input)
            configured.configuration.put(TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK) { storage ->
                with(storage) { ClassGeneratorExtension.registerExtension(failingExtension) }
            }
            val frontendOutput = checkNotNull(JvmFrontendPipelinePhase.executePhase(configured))
            val fir2IrOutput = checkNotNull(JvmFir2IrPipelinePhase.executePhase(frontendOutput))
            val loweredOutput = JvmLoweringsPipelinePhase.executePhase(fir2IrOutput)

            val error = assertThrows<Throwable> { JvmCodegenPipelinePhase.executePhase(loweredOutput) }
            assertTrue(generateSequence(error) { it.cause }.any { it is CodegenTaskFailure }, error.stackTraceToString())
        } finally {
            disposeRootDisposable(disposable)
        }

        assertTrue(codegenThreads.isNotEmpty(), "no class was generated")
        assertFalse(Thread.currentThread() in codegenThreads, "classes were generated on the test thread, not on the codegen pool")
        for (thread in codegenThreads) {
            thread.join(TimeUnit.SECONDS.toMillis(10))
            assertFalse(thread.isAlive, "$thread is still alive after the failed compilation")
        }
    }

    private class CodegenTaskFailure : RuntimeException("Codegen task failed on purpose")
}

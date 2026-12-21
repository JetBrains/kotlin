/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.jklib.test

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.AbstractCliTest
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.jklib.JKlibIrCompilation
import org.jetbrains.kotlin.cli.jklib.K2JKlibCompiler
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.test.MockLibraryUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@ResourceLock(Resources.SYSTEM_ERR)
class JKlibJavaInteropIntegrationTest {

    @Test
    fun testJavaExtendingKotlinClassFromKlib(@TempDir tempDir: File) {
        val stdlibKlib = ForTestCompileRuntime.jklibStdlibForTests().path
        val stdlibJar = ForTestCompileRuntime.runtimeJarForTests().path

        val libADir = File(tempDir, "libA").apply { mkdirs() }
        val classFromKotlin = File(libADir, "ClassFromKotlin.kt").apply {
            writeText(
                """
                package test.dep.kotlin
                open class ClassFromKotlin {
                    val prop: String = "OK"
                    open fun foo(): String = "OK"
                }
                """.trimIndent()
            )
        }
        val klibA = File(tempDir, "libA.klib")
        val resA = AbstractCliTest.executeCompilerGrabOutput(
            K2JKlibCompiler(),
            listOf(
                classFromKotlin.path,
                "-d", klibA.path,
                "-module-name", "libA",
                "-no-stdlib",
                "-Xklib=$stdlibKlib"
            )
        )
        assertEquals(ExitCode.OK, resA.second, "Failed to compile libA klib: ${resA.first}")

        val jarA = File(tempDir, "libA.jar")
        val resAJvm = AbstractCliTest.executeCompilerGrabOutput(
            K2JVMCompiler(),
            listOf(
                classFromKotlin.path,
                "-d", jarA.path,
                "-no-stdlib",
                "-classpath", stdlibJar
            )
        )
        assertEquals(ExitCode.OK, resAJvm.second, "Failed to compile libA jar: ${resAJvm.first}")

        val libBDir = File(tempDir, "libB").apply { mkdirs() }
        File(libBDir, "ClassFromJava.java").apply {
            writeText(
                """
                package test.dep.java;
                
                import test.dep.kotlin.ClassFromKotlin;
                
                public class ClassFromJava extends ClassFromKotlin {
                  public String foo() {
                    return super.foo();
                  }
                }
                """.trimIndent()
            )
        }
        val jarB = MockLibraryUtil.compileJavaFilesLibraryToJar(
            libBDir.path,
            "libB",
            extraClasspath = listOf(jarA.path),
        )

        val mainDir = File(tempDir, "main").apply { mkdirs() }
        val mainKt = File(mainDir, "Main.kt").apply {
            writeText(
                """
                package test
                
                import test.dep.java.ClassFromJava;
                
                fun test() {
                    val j = ClassFromJava()
                    val z = j.foo()
                    val x = j.prop
                }
                """.trimIndent()
            )
        }
        val mainKlib = File(tempDir, "main.klib")
        val compiler = K2JKlibCompiler()
        val args = compiler.createArguments()
        compiler.parseArguments(
            arrayOf(
                mainKt.path,
                "-d", mainKlib.path,
                "-module-name", "main",
                "-no-stdlib",
                "-classpath", jarB.path,
                "-Xklib=$stdlibKlib${File.pathSeparator}${klibA.path}"
            ),
            args
        )
        val messageCollector = MessageCollectorImpl()
        val compilation = compiler.compileToIr(args, messageCollector)
            ?: error("compileToIr returned null. Messages:\n" + messageCollector.messages.joinToString("\n"))
        compilation.close()
    }

    @Test
    fun testIrCompilationLifetime(@TempDir tempDir: File) {
        val stdlibKlib = ForTestCompileRuntime.jklibStdlibForTests().path
        val pluginDirectory = File(tempDir, "plugin")
        pluginDirectory.resolve("META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar").apply {
            parentFile.mkdirs()
            writeText(JKlibLifetimeTestRegistrar::class.java.name)
        }
        JKlibLifetimeTestRegistrar.disposeCount.set(0)
        fun compileToIr(source: String, messageCollector: MessageCollectorImpl): JKlibIrCompilation? {
            val mainKt = File(tempDir, "Main.kt").apply { writeText(source) }
            val compiler = K2JKlibCompiler()
            val args = compiler.createArguments()
            compiler.parseArguments(
                arrayOf(
                    mainKt.path, "-d", File(tempDir, "main.klib").path, "-module-name", "main", "-no-stdlib", "-Xklib=$stdlibKlib",
                    "-Xplugin=${pluginDirectory.absolutePath}",
                ),
                args
            )
            return compiler.compileToIr(args, messageCollector)
        }

        val messageCollector = MessageCollectorImpl()
        val compilation = compileToIr("package test\nfun test(): String = \"OK\"\n", messageCollector)
            ?: error("compileToIr returned null. Messages:\n" + messageCollector.messages.joinToString("\n"))
        compilation.use {
            assertEquals(0, JKlibLifetimeTestRegistrar.disposeCount.get())
            assertEquals(listOf("Main.kt"), it.result.moduleFragment.files.map { file -> File(file.fileEntry.name).name })
        }
        assertEquals(1, JKlibLifetimeTestRegistrar.disposeCount.get())
        compilation.close()
        assertEquals(1, JKlibLifetimeTestRegistrar.disposeCount.get())

        val failedMessageCollector = MessageCollectorImpl()
        assertNull(compileToIr("package test\nfun test(): String = unresolved\n", failedMessageCollector))
        assertEquals(2, JKlibLifetimeTestRegistrar.disposeCount.get())
        assertTrue(failedMessageCollector.hasErrors(), failedMessageCollector.messages.joinToString("\n"))

        val rootDisposable = Disposer.newDisposable()
        val compiler = K2JKlibCompiler()
        val args = compiler.createArguments()
        val mainKt = File(tempDir, "Main.kt").apply { writeText("package test\nfun test(): String = \"OK\"\n") }
        compiler.parseArguments(
            arrayOf(
                mainKt.path, "-d", File(tempDir, "main.klib").path, "-module-name", "main", "-no-stdlib", "-Xklib=$stdlibKlib",
                "-Xplugin=${pluginDirectory.absolutePath}",
            ),
            args
        )
        val deprecatedMessageCollector = MessageCollectorImpl()
        val deprecatedResult = @Suppress("DEPRECATION") compiler.compileToIr(args, deprecatedMessageCollector, rootDisposable)
        assertNotNull(deprecatedResult, deprecatedMessageCollector.messages.joinToString("\n"))
        assertEquals(2, JKlibLifetimeTestRegistrar.disposeCount.get())
        Disposer.dispose(rootDisposable)
        assertEquals(3, JKlibLifetimeTestRegistrar.disposeCount.get())
    }

    @Test
    @Disabled("The fix is reverted due to KT-87507")
    fun testJavaExtendingNestedKotlinClassFromKlib(@TempDir tempDir: File) {
        val stdlibKlib = ForTestCompileRuntime.jklibStdlibForTests().path
        val stdlibJar = ForTestCompileRuntime.runtimeJarForTests().path

        val libADir = File(tempDir, "libA").apply { mkdirs() }
        val outerKt = File(libADir, "Outer.kt").apply {
            writeText(
                """
                package test

                open class Outer {
                    open class Inner {
                        val prop: String = "OK"
                        fun foo(): String = "OK"
                    }
                }
                """.trimIndent()
            )
        }

        val klibA = File(tempDir, "libA.klib")
        val resA = AbstractCliTest.executeCompilerGrabOutput(
            K2JKlibCompiler(),
            listOf(
                outerKt.path,
                "-d", klibA.path,
                "-module-name", "libA",
                "-no-stdlib",
                "-Xklib=$stdlibKlib"
            )
        )
        assertEquals(ExitCode.OK, resA.second, "Failed to compile libA klib: ${resA.first}")

        val jarA = File(tempDir, "libA.jar")
        val resAJvm = AbstractCliTest.executeCompilerGrabOutput(
            K2JVMCompiler(),
            listOf(
                outerKt.path,
                "-d", jarA.path,
                "-no-stdlib",
                "-classpath", stdlibJar
            )
        )
        assertEquals(ExitCode.OK, resAJvm.second, "Failed to compile libA jar: ${resAJvm.first}")

        val libBDir = File(tempDir, "libB").apply { mkdirs() }
        File(libBDir, "JavaClass.java").apply {
            writeText(
                """
                package test;

                public class JavaClass extends Outer.Inner {
                }
                """.trimIndent()
            )
        }

        val jarB = MockLibraryUtil.compileJavaFilesLibraryToJar(
            libBDir.path,
            "libB",
            extraClasspath = listOf(jarA.path),
        )

        val mainDir = File(tempDir, "main").apply { mkdirs() }
        val mainKt = File(mainDir, "Main.kt").apply {
            writeText(
                """
                package test

                fun test() {
                    val j = JavaClass()
                    val x = j.prop
                }
                """.trimIndent()
            )
        }

        val mainKlib = File(tempDir, "main.klib")
        val compiler = K2JKlibCompiler()
        val args = compiler.createArguments()
        compiler.parseArguments(
            arrayOf(
                mainKt.path,
                "-d", mainKlib.path,
                "-module-name", "main",
                "-no-stdlib",
                "-classpath", jarB.path,
                "-Xklib=$stdlibKlib${File.pathSeparator}${klibA.path}"
            ),
            args
        )

        val messageCollector = MessageCollectorImpl()
        val compilation = compiler.compileToIr(args, messageCollector)
            ?: error("compileToIr returned null. Messages:\n" + messageCollector.messages.joinToString("\n"))
        compilation.close()
    }
}

@OptIn(ExperimentalCompilerApi::class)
class JKlibLifetimeTestRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String get() = "jklib-lifetime-test"
    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        registerDisposable { disposeCount.incrementAndGet() }
    }

    companion object {
        val disposeCount = AtomicInteger()
    }
}

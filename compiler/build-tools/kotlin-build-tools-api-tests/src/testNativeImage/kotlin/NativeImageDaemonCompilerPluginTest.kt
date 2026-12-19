/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CompilerPlugin
import org.jetbrains.kotlin.buildtools.api.arguments.CompilerPluginOption
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertClassDeclarationsContain
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogDoesNotContainPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertOutputs
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectFailWithError
import org.jetbrains.kotlin.buildtools.tests.compilation.model.LogLevel
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.buildtools.tests.compilation.util.nativeImageDistPath
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Paths

@DisplayName("Compiler plugins with the native image daemon")
class NativeImageDaemonCompilerPluginTest : BaseCompilationTest() {

    @Test
    @DisplayName("Compiles with compiler plugins that are bundled into the native image")
    @TestMetadata("compiler-plugins")
    fun testSupportedCompilerPlugins() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                module("compiler-plugins").compile(compilationConfigAction = { operation ->
                    operation.compilerArguments[CommonCompilerArguments.COMPILER_PLUGINS] = listOf(noArgPlugin, assignmentPlugin)
                }) {
                    assertLogDoesNotContainPatterns(LogLevel.WARN, UNSUPPORTED_PLUGINS_WARNING)
                    assertOutputs(
                        "GenerateAssignment.class",
                        "GenerateNoArgsConstructor.class",
                        "AssignableClass.class",
                        "AssignableClassKt.class",
                        "SomeClass.class",
                        "AssignmentUsageKt.class",
                    )
                    assertClassDeclarationsContain(
                        classFqn = "SomeClass",
                        setOf(
                            "public SomeClass();",
                            "public SomeClass(int, AssignableClass);",
                        )
                    )
                }
            }
        }
    }

    @Test
    @DisplayName("Fails when a compiler plugin that is not bundled into the native image is used")
    @TestMetadata("sandbox-plugin")
    fun testUnsupportedCompilerPlugin() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                module("sandbox-plugin").compile(compilationConfigAction = { operation ->
                    operation.compilerArguments[CommonCompilerArguments.COMPILER_PLUGINS] = listOf(sandboxPlugin)
                }) {
                    expectFailWithError(
                        "(?s).*java\\.lang\\.ClassNotFoundException: ${Regex.escape(SANDBOX_PLUGIN_REGISTRAR)}.*".toRegex()
                    )
                    assertLogContainsPatterns(
                        LogLevel.WARN,
                        "(?s)The following compiler plugins are not supported by the native image daemon.*${Regex.escape(SANDBOX_PLUGIN_REGISTRAR)} from .*".toRegex()
                    )
                }
            }
        }
    }

    private val noArgPlugin: CompilerPlugin
        get() = compilerPlugin(
            NOARG_PLUGIN_ID,
            "NOARG_COMPILER_PLUGIN",
            listOf(CompilerPluginOption("annotation", "GenerateNoArgsConstructor")),
        )

    private val assignmentPlugin: CompilerPlugin
        get() = compilerPlugin(
            ASSIGNMENT_PLUGIN_ID,
            "ASSIGNMENT_COMPILER_PLUGIN",
            listOf(CompilerPluginOption("annotation", "GenerateAssignment")),
        )

    private val sandboxPlugin: CompilerPlugin
        get() = compilerPlugin(SANDBOX_PLUGIN_ID, "PLUGIN_SANDBOX", emptyList())

    private fun compilerPlugin(
        pluginId: String,
        classpathSystemProperty: String,
        arguments: List<CompilerPluginOption>,
    ): CompilerPlugin = CompilerPlugin(
        pluginId = pluginId,
        classpath = System.getProperty(classpathSystemProperty).split(File.pathSeparator).map { Paths.get(it) },
        rawArguments = arguments,
        orderingRequirements = emptySet(),
    )

    private companion object {
        const val NOARG_PLUGIN_ID = "org.jetbrains.kotlin.noarg"
        const val ASSIGNMENT_PLUGIN_ID = "org.jetbrains.kotlin.assignment"
        const val SANDBOX_PLUGIN_ID = "org.jetbrains.kotlin.plugin.sandbox"
        const val SANDBOX_PLUGIN_REGISTRAR = "org.jetbrains.kotlin.plugin.sandbox.fir.FirPluginPrototypeComponentRegistrar"
        val UNSUPPORTED_PLUGINS_WARNING = "(?s).*The following compiler plugins are not supported by the native image daemon.*".toRegex()
    }
}

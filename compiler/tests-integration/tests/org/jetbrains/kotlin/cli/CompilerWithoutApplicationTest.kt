/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.CompilerSystemProperties
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JSCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.js.K2JSCompiler
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension
import org.jetbrains.kotlin.extensions.ProjectIndependentCompilerConfigurationExtension
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.test.TestCaseWithTmpdir
import org.jetbrains.kotlin.utils.PathUtil
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals

/**
 * Compiles with the KMP parse tree kind in a fresh JVM, and checks that no IntelliJ application was created. The application environment
 * is kept alive after the compilation, so an application created on the way is still there at the end.
 */
class CompilerWithoutApplicationTest : TestCaseWithTmpdir() {
    @Test
    fun testJsKlibCompilationCreatesNoApplication() {
        assertApplication(created = false, K2JSCompiler::class.java, jsArguments(), useKmpParser = true)
    }

    @Test
    fun testJsKlibCompilationWithLightTreeCreatesApplication() {
        assertApplication(created = true, K2JSCompiler::class.java, jsArguments(), useKmpParser = false)
    }

    @Test
    fun testWasmKlibCompilationCreatesNoApplication() {
        assertApplication(created = false, KotlinWasmCompiler::class.java, wasmArguments(), useKmpParser = true)
    }

    @Test
    fun testPluginDisposedOnce() {
        for (useKmpParser in listOf(true, false)) {
            assertPluginDisposedOnce(K2JSCompiler::class.java, jsArguments(), useKmpParser)
            assertPluginDisposedOnce(KotlinWasmCompiler::class.java, wasmArguments(), useKmpParser)
        }
    }

    @Test
    fun testPluginDisposedOnceWithProjectDependentPlugin() {
        for ([compiler, arguments] in listOf(K2JSCompiler::class.java to jsArguments(), KotlinWasmCompiler::class.java to wasmArguments())) {
            val output = assertPluginDisposedOnce(compiler, arguments, useKmpParser = true, pluginMode = PluginMode.PROJECT)
            assertApplicationCreated(output)
        }
    }

    @Test
    fun testPluginSwitchingToLightTree() {
        for ([compiler, arguments] in listOf(K2JSCompiler::class.java to jsArguments(), KotlinWasmCompiler::class.java to wasmArguments())) {
            val output = assertPluginDisposedOnce(compiler, arguments, useKmpParser = true, pluginMode = PluginMode.LIGHT_TREE)
            assertApplicationCreated(output)
        }
    }

    private fun jsArguments(): List<String> = listOf(
        K2JSCompilerArguments::libraries.cliArgument, PathUtil.kotlinPathsForCompiler.jsStdLibKlibPath.absolutePath,
        K2JSCompilerArguments::outputDir.cliArgument(tmpdir.resolve("klib").absolutePath),
        K2JSCompilerArguments::moduleName.cliArgument("main"),
        writeSource().absolutePath,
    )

    private fun wasmArguments(): List<String> = listOf(
        KotlinWasmCompilerArguments::libraries.cliArgument(PathUtil.kotlinPathsForCompiler.wasmJsStdLibKlibPath.absolutePath),
        KotlinWasmCompilerArguments::outputDir.cliArgument(tmpdir.resolve("wasm").absolutePath),
        KotlinWasmCompilerArguments::moduleName.cliArgument("main"),
        writeSource().absolutePath,
    )

    private fun writeSource(text: String? = null): File = tmpdir.resolve("main.kt").apply {
        if (text != null) writeText(text + "\n")
        else if (!exists()) writeText("fun main() { println(listOf(1, 2).sum()) }\n")
    }

    private fun assertApplication(created: Boolean, compiler: Class<out CLICompiler<*>>, arguments: List<String>, useKmpParser: Boolean) {
        val output = runCompiler(compiler, arguments, useKmpParser)
        assertEquals("exitCode=OK, application=$created", output.lines().last { it.isNotBlank() }, output)
    }

    private fun assertApplicationCreated(output: String) {
        assertEquals("application=true", output.lines().last { it.isNotBlank() }.substringAfter(", "), output)
    }

    /** Compiles with [CompilerWithoutApplicationTestRegistrar] in [pluginMode]; the registrar's disposable must run exactly once. */
    private fun assertPluginDisposedOnce(
        compiler: Class<out CLICompiler<*>>,
        arguments: List<String>,
        useKmpParser: Boolean,
        pluginMode: PluginMode = PluginMode.NONE,
        expectedExitCode: String = "OK",
    ): String {
        val pluginDirectory = tmpdir.resolve("plugin")
        pluginDirectory.resolve("META-INF/services/${CompilerPluginRegistrar::class.java.name}").apply {
            parentFile.mkdirs()
            writeText(CompilerWithoutApplicationTestRegistrar::class.java.name)
        }
        val output = runCompiler(
            compiler,
            arguments + CommonCompilerArguments::pluginClasspaths.cliArgument(pluginDirectory.absolutePath),
            useKmpParser,
            jvmArguments = listOf("-D$PLUGIN_MODE_PROPERTY=${pluginMode.name}"),
        )
        val description = "${compiler.simpleName}, useKmpParser=$useKmpParser, $pluginMode:\n$output"
        assertEquals(1, output.lines().count { it == PLUGIN_REGISTERED }, description)
        assertEquals(1, output.lines().count { it == PLUGIN_DISPOSED }, description)
        assertEquals(
            "exitCode=$expectedExitCode", output.lines().last { it.startsWith("exitCode=") }.substringBefore(", "), description,
        )
        return output
    }

    private fun runCompiler(
        compiler: Class<out CLICompiler<*>>,
        arguments: List<String>,
        useKmpParser: Boolean,
        jvmArguments: List<String> = emptyList(),
    ): String {
        val compilerArguments = if (useKmpParser) arguments + CommonCompilerArguments::useKmpParser.cliArgument else arguments
        val argFile = Files.createTempFile("compilerWithoutApplication", ".args").toFile()
        val outputFile = tmpdir.resolve("childOutput.txt")
        try {
            val systemProperties = System.getProperties().stringPropertyNames()
                .filter { it.startsWith("kotlin.") || it.startsWith("idea.") }
                .map { "-D$it=${System.getProperty(it)}" }
            argFile.writeText(
                (systemProperties + jvmArguments + listOf(
                    "-D${CompilerSystemProperties.KOTLIN_COMPILER_ENVIRONMENT_KEEPALIVE_PROPERTY.property}=true",
                    "-cp", System.getProperty("java.class.path"),
                    CompilerWithoutApplicationMain::class.java.name,
                    compiler.name,
                ) + compilerArguments)
                    .joinToString("\n") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }
            )
            val java = File(System.getProperty("java.home"), "bin/java").path
            // the output goes to a file: a hung child keeps its stdout open, so reading it would block the timeout below
            val process = ProcessBuilder(java, "@${argFile.path}").redirectErrorStream(true).redirectOutput(outputFile).start()
            if (!process.waitFor(5, TimeUnit.MINUTES)) {
                process.destroyForcibly().waitFor()
                error("The child JVM did not finish:\n${outputFile.readText()}")
            }
            val output = outputFile.readText()
            assertEquals(0, process.exitValue(), output)
            return output
        } finally {
            argFile.delete()
            outputFile.delete()
        }
    }
}

object CompilerWithoutApplicationMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val compiler = Class.forName(args.first()).getDeclaredConstructor().newInstance() as CLICompiler<*>
        val exitCode = compiler.exec(System.out, *args.drop(1).toTypedArray())
        println("exitCode=$exitCode, application=${ApplicationManager.getApplication() != null}")
    }
}

private const val PLUGIN_MODE_PROPERTY = "compilerWithoutApplication.pluginMode"
private const val PLUGIN_REGISTERED = "compilerWithoutApplication: plugin registered"
private const val PLUGIN_DISPOSED = "compilerWithoutApplication: plugin disposed"

private enum class PluginMode { NONE, PROJECT, LIGHT_TREE }

/** Loaded by the child JVM from a plugin classpath with only the service file; [PLUGIN_MODE_PROPERTY] selects what else it does. */
class CompilerWithoutApplicationTestRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String get() = "compilerWithoutApplicationTest"
    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        println(PLUGIN_REGISTERED)
        registerDisposable { println(PLUGIN_DISPOSED) }
        when (val mode = PluginMode.valueOf(System.getProperty(PLUGIN_MODE_PROPERTY))) {
            PluginMode.NONE -> {}
            PluginMode.PROJECT -> CompilerConfigurationExtension.registerExtension(ProjectDependentUpdate())
            else -> CompilerConfigurationExtension.registerExtension(ProjectIndependentUpdate(mode))
        }
    }

    private class ProjectDependentUpdate : CompilerConfigurationExtension {
        override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {}
    }

    private class ProjectIndependentUpdate(private val mode: PluginMode) : ProjectIndependentCompilerConfigurationExtension {
        override fun updateConfiguration(configuration: CompilerConfiguration) {
            when (mode) {
                PluginMode.LIGHT_TREE -> configuration.parseTreeKind = LightTreeParseTreeKind
                else -> error("Unexpected $mode")
            }
        }

        override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {
            updateConfiguration(configuration)
        }
    }
}

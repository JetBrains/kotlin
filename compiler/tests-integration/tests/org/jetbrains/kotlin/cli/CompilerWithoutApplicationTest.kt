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
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2MetadataCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.js.K2JSCompiler
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.useFastJarFileSystem
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.config.useNioJvmDependenciesIndex
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension
import org.jetbrains.kotlin.extensions.ProjectIndependentCompilerConfigurationExtension
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.test.TestCaseWithTmpdir
import org.jetbrains.kotlin.utils.PathUtil
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
    fun testJvmCompilationCreatesNoApplication() {
        assumeUnmappingPossible()
        assertApplication(created = false, K2JVMCompiler::class.java, jvmArguments(), useKmpParser = true)
    }

    @Test
    fun testJvmModuleChunkCreatesNoApplication() {
        assumeUnmappingPossible()
        compileModuleChunk { arguments -> assertApplication(created = false, K2JVMCompiler::class.java, arguments, useKmpParser = true) }
    }

    @Test
    fun testJvmModuleChunkWithPsi() {
        compileModuleChunk { arguments ->
            assertPluginDisposedOnce(K2JVMCompiler::class.java, arguments, useKmpParser = false, pluginMode = PluginMode.PSI)
        }
    }

    @Test
    fun testJvmCompilationWithLightTreeCreatesApplication() {
        assertApplication(created = true, K2JVMCompiler::class.java, jvmArguments(), useKmpParser = false)
    }

    @Test
    fun testJvmCompilationWithoutFastJarCreatesApplication() {
        val arguments = jvmArguments() + K2JVMCompilerArguments::useFastJarFileSystem.cliArgument("false")
        assertApplication(created = true, K2JVMCompiler::class.java, arguments, useKmpParser = true)
    }

    @Test
    fun testMetadataCompilationCreatesNoApplication() {
        assumeUnmappingPossible()
        assertApplication(created = false, KotlinMetadataCompiler::class.java, metadataArguments(), useKmpParser = true)
    }

    @Test
    fun testMetadataCompilationWithLightTreeCreatesApplication() {
        assertApplication(created = true, KotlinMetadataCompiler::class.java, metadataArguments(), useKmpParser = false)
    }

    @Test
    fun testPluginDisposedOnce() {
        for (useKmpParser in listOf(true, false)) {
            assertPluginDisposedOnce(K2JVMCompiler::class.java, jvmArguments(), useKmpParser)
            assertPluginDisposedOnce(K2JSCompiler::class.java, jsArguments(), useKmpParser)
            assertPluginDisposedOnce(KotlinWasmCompiler::class.java, wasmArguments(), useKmpParser)
            assertPluginDisposedOnce(KotlinMetadataCompiler::class.java, metadataArguments(), useKmpParser)
        }
    }

    @Test
    fun testPluginDisposedOnceOnCompilationError() {
        writeSource("fun main() { unresolved() }")
        assertPluginDisposedOnce(K2JVMCompiler::class.java, jvmArguments(), useKmpParser = true, expectedExitCode = "COMPILATION_ERROR")
    }

    @Test
    fun testPluginDisposedOnceOnPluginFailure() {
        assertPluginDisposedOnce(
            K2JVMCompiler::class.java, jvmArguments(), useKmpParser = true, pluginMode = PluginMode.FAIL, expectedExitCode = "INTERNAL_ERROR",
        )
    }

    @Test
    fun testPluginDisposedOnceWithProjectDependentPlugin() {
        for ([compiler, arguments] in listOf(
            K2JVMCompiler::class.java to jvmArguments(),
            K2JSCompiler::class.java to jsArguments(),
            KotlinWasmCompiler::class.java to wasmArguments(),
            KotlinMetadataCompiler::class.java to metadataArguments(),
        )) {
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

    @Test
    fun testPluginDisablingJavaDirect() {
        val output = assertPluginDisposedOnce(
            K2JVMCompiler::class.java, jvmArguments(), useKmpParser = true, pluginMode = PluginMode.DISABLE_JAVA_DIRECT,
        )
        assertApplicationCreated(output)
    }

    @Test
    fun testPluginDisablingFastJar() {
        for ([compiler, arguments] in listOf(K2JVMCompiler::class.java to jvmArguments(), KotlinMetadataCompiler::class.java to metadataArguments())) {
            val output = assertPluginDisposedOnce(compiler, arguments, useKmpParser = true, pluginMode = PluginMode.DISABLE_FAST_JAR)
            assertApplicationCreated(output)
        }
    }

    @Test
    fun testPluginDisablingNioIndex() {
        for ([compiler, arguments] in listOf(K2JVMCompiler::class.java to jvmArguments(), KotlinMetadataCompiler::class.java to metadataArguments())) {
            val output = assertPluginDisposedOnce(compiler, arguments, useKmpParser = true, pluginMode = PluginMode.DISABLE_NIO_INDEX)
            assertApplicationCreated(output)
        }
    }

    private fun compileModuleChunk(compile: (arguments: List<String>) -> Unit) {
        val root = tmpdir.canonicalFile
        val sourcesA = root.resolve("a").apply { mkdirs() }
        sourcesA.resolve("a.kt").writeText("package a\ninline fun twice(x: Int): Int = x * 2\n")
        val sourcesB = root.resolve("b").apply { mkdirs() }
        sourcesB.resolve("b.kt").writeText("package b\nfun main() { println(a.twice(21)) }\n")
        val outputA = root.resolve("outA")
        val stdlib = ForTestCompileRuntime.runtimeJarForTests().absolutePath
        val buildFile = tmpdir.resolve("build.xml").apply {
            writeText(
                """
                <modules>
                  <module name="a" type="java-production" outputDir="${outputA.absolutePath}">
                    <sources path="${sourcesA.absolutePath}"/>
                    <classpath path="$stdlib"/>
                  </module>
                  <module name="b" type="java-production" outputDir="${root.resolve("outB").absolutePath}">
                    <sources path="b/b.kt"/>
                    <classpath path="$stdlib"/>
                    <classpath path="${outputA.absolutePath}"/>
                  </module>
                </modules>
                """.trimIndent()
            )
        }
        val arguments = listOf(
            K2JVMCompilerArguments::noStdlib.cliArgument,
            K2JVMCompilerArguments::buildFile.cliArgument, buildFile.absolutePath,
        )
        compile(arguments)
        val outputs = tmpdir.walkTopDown().joinToString("\n")
        assertTrue(outputA.resolve("a/AKt.class").isFile, outputs)
        assertTrue(root.resolve("outB/b/BKt.class").isFile, outputs)
        assertFalse(outputA.resolve("b/BKt.class").exists(), outputs)
        assertFalse(root.resolve("outB/a/AKt.class").exists(), outputs)
    }

    private fun assumeUnmappingPossible() {
        val archives = FastJarFileSystem.createArchiveCacheIfUnmappingPossible()
        // without unmapping, the classpath environment reads the jars through the application's file system
        assumeTrue(archives != null, "Mapped buffers cannot be unmapped on this runtime")
        archives?.clear()
    }

    private fun metadataArguments(): List<String> = listOf(
        K2MetadataCompilerArguments::classpath.cliArgument, ForTestCompileRuntime.stdlibCommonForTests().absolutePath,
        K2MetadataCompilerArguments::destination.cliArgument, tmpdir.resolve("common").absolutePath,
        K2MetadataCompilerArguments::moduleName.cliArgument("main"),
        writeSource().absolutePath,
    )

    private fun jvmArguments(): List<String> = listOf(
        K2JVMCompilerArguments::noStdlib.cliArgument,
        K2JVMCompilerArguments::classpath.cliArgument, ForTestCompileRuntime.runtimeJarForTests().absolutePath,
        K2JVMCompilerArguments::destination.cliArgument, tmpdir.resolve("classes").absolutePath,
        writeSource().absolutePath,
    )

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
        else if (!exists()) writeText("fun main() { println(listOf(1, 2).map { it * 2 }.sum()) }\n")
    }

    private fun assertApplication(created: Boolean, compiler: Class<out CLICompiler<*>>, arguments: List<String>, useKmpParser: Boolean) {
        val output = runCompiler(compiler, arguments, useKmpParser)
        assertEquals("exitCode=OK, application=$created", output.lines().last { it.isNotBlank() }, output)
    }

    private fun assertApplicationCreated(output: String) {
        assertEquals("application=true", output.lines().last { it.isNotBlank() }.substringAfter(", "), output)
    }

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

private enum class PluginMode { NONE, FAIL, PROJECT, LIGHT_TREE, PSI, DISABLE_JAVA_DIRECT, DISABLE_FAST_JAR, DISABLE_NIO_INDEX }

/** Loaded by the child JVM from a plugin classpath with only the service file; [PLUGIN_MODE_PROPERTY] selects what else it does. */
class CompilerWithoutApplicationTestRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String get() = "compilerWithoutApplicationTest"
    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        println(PLUGIN_REGISTERED)
        registerDisposable { println(PLUGIN_DISPOSED) }
        when (val mode = PluginMode.valueOf(System.getProperty(PLUGIN_MODE_PROPERTY))) {
            PluginMode.NONE -> {}
            PluginMode.FAIL -> error("The test plugin fails after registering its disposable")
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
                PluginMode.PSI -> configuration.parseTreeKind = PsiParseTreeKind
                PluginMode.DISABLE_JAVA_DIRECT -> configuration.useJavaDirect = false
                PluginMode.DISABLE_FAST_JAR -> configuration.useFastJarFileSystem = false
                PluginMode.DISABLE_NIO_INDEX -> configuration.useNioJvmDependenciesIndex = false
                else -> error("Unexpected $mode")
            }
        }

        override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {
            updateConfiguration(configuration)
        }
    }
}

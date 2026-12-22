/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.host

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.messages.*
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.codegen.CompilationException
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.compiler.plugin.tryApplyPluginConfigurationUpdates
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.outputDirectory
import org.jetbrains.kotlin.config.useFir
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.script.loadScriptingPlugin
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerWithEnvironmentFactory
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.reporter
import org.jetbrains.kotlin.scripting.compiler.test.TestScriptWithRequire
import org.jetbrains.kotlin.scripting.compiler.test.TestScriptWithRequireConfiguration
import org.jetbrains.kotlin.scripting.test.updateWithBaseCompilerArguments
import org.jetbrains.kotlin.scripting.test.FIB_SCRIPT_OUTPUT_TAIL
import org.jetbrains.kotlin.scripting.test.NUM_4_LINE
import org.jetbrains.kotlin.scripting.test.assertEqualsTrimmed
import org.jetbrains.kotlin.scripting.test.captureOut
import org.jetbrains.kotlin.scripting.configuration.ScriptingConfigurationKeys
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.resolve.ScriptLightVirtualFile
import org.jetbrains.kotlin.scripting.resolve.VirtualFileScriptSource
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestJdkKind
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.jetbrains.kotlin.utils.tryConstructClassFromStringArgs
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URLClassLoader
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.StringScriptSource
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.BasicJvmScriptEvaluator
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.jvm
import kotlin.test.*
import kotlinx.coroutines.runBlocking

@MustRunAlways
class ScriptTest {
    @Test
    fun testStandardScriptWithParams() {
        val aClass = compileScript("fib_std.kts")
        assertNotNull(aClass)
        val out = captureOut {
            val anObj = tryConstructClassFromStringArgs(aClass, listOf("4", "comment"))
            assertNotNull(anObj)
        }
        assertEqualsTrimmed("$NUM_4_LINE (comment)$FIB_SCRIPT_OUTPUT_TAIL", out)
    }

    @Test
    fun testStandardScriptWithoutParams() {
        val aClass = compileScript("fib_std.kts")
        assertNotNull(aClass)
        val out = captureOut {
            val anObj = tryConstructClassFromStringArgs(aClass, emptyList())
            assertNotNull(anObj)
        }
        assertEqualsTrimmed("$NUM_4_LINE (none)$FIB_SCRIPT_OUTPUT_TAIL", out)
    }

    @Test
    fun testStandardScriptWithSaving(@TempDir tmpDir: File) {
        val compiledScript = compileCompiledScript("fib_std.kts", outputDirectory = tmpDir).valueOrThrow()
        val aClass = scriptClass(compiledScript)
        val out1 = captureOut {
            val anObj = tryConstructClassFromStringArgs(aClass, emptyList())
            assertNotNull(anObj)
        }
        assertEqualsTrimmed("$NUM_4_LINE (none)$FIB_SCRIPT_OUTPUT_TAIL", out1)
        val savedClassFile = tmpDir.resolve(aClass.name.replace('.', '/') + ".class")
        assertTrue(savedClassFile.isFile, "the compiler was expected to save the class files of the script to $tmpDir")
        val savedClassLoader = URLClassLoader(arrayOf(tmpDir.toURI().toURL()), aClass.classLoader)
        val aClassSaved = savedClassLoader.loadClass(aClass.name)
        assertNotNull(aClassSaved)
        val out2 = captureOut {
            val anObjSaved = tryConstructClassFromStringArgs(aClassSaved, emptyList())
            assertNotNull(anObjSaved)
        }
        assertEqualsTrimmed("$NUM_4_LINE (none)$FIB_SCRIPT_OUTPUT_TAIL", out2)
    }

    @Test
    fun testUseCompilerInternals() {
        val scriptClass = compileScript("use_compiler_internals.kts")!!
        assertEquals("OK", captureOut {
            tryConstructClassFromStringArgs(scriptClass, emptyList())!!
        })
    }

    @Test
    fun testKt42530() {
        val aClass = compileScript("kt42530.kts")
        assertNotNull(aClass)
        val out = captureOut {
            val anObj = tryConstructClassFromStringArgs(aClass, emptyList())
            assertNotNull(anObj)
        }
        assertEqualsTrimmed("[(1, a)]", out)
    }

    @Test
    fun testMetadataFlag() {
        // Test that we're writing the flag to [Metadata.extraInt] that distinguishes scripts from other classes.

        fun Class<*>.isFlagSet(): Boolean {
            val metadata = annotations.single { it.annotationClass.java.name == Metadata::class.java.name }
            val extraInt = metadata.javaClass.methods.single { it.name == JvmAnnotationNames.METADATA_EXTRA_INT_FIELD_NAME }
            return (extraInt(metadata) as Int) and JvmAnnotationNames.METADATA_SCRIPT_FLAG != 0
        }

        val scriptClass = compileScript("metadata_flag.kts") ?: throw AssertionError("compilation failed")
        assertTrue(scriptClass.isFlagSet(), "Script class SHOULD have the metadata flag set")
        assertFalse(
            scriptClass.classLoader.loadClass($$"Metadata_flag$RandomClass").isFlagSet(),
            "Non-script class in a script should NOT have the metadata flag set"
        )
    }

    @Test
    fun testImportedScriptRefinementErrorIsReported(@TempDir tmpDir: File) {
        tmpDir.resolve("main.req1.kts").writeText("@file:Import(\"imported.req1.kts\")\n")
        tmpDir.resolve("imported.req1.kts").writeText("@file:Import(\"nonexistent.req1.kts\")\n")

        when (val result = compileScriptWithDefinition(tmpDir.resolve("main.req1.kts"))) {
            is ResultWithDiagnostics.Success ->
                fail("main.req1.kts with a missing import in an imported script was expected to fail, but succeeded")

            is ResultWithDiagnostics.Failure -> {
                val messages = result.reports.joinToString("\n") { it.message }
                val errorReports = result.reports.filter { it.message.contains("Imported source file not found") }
                assertEquals(1, errorReports.size, "expected exactly one \"Imported source file not found\" report, got:\n$messages")
                val errorReport = errorReports.single()
                assertEquals(ScriptDiagnostic.Severity.ERROR, errorReport.severity)
                assertEquals(
                    tmpDir.resolve("imported.req1.kts").canonicalPath,
                    errorReport.sourcePath?.let { File(it).canonicalPath }
                )
            }
        }
    }

    @Test
    fun testImportedScriptsOfAllSourceKinds(@TempDir tmpDir: File) {
        tmpDir.resolve("leaf.req1.kts").writeText("val leaf = \"leaf\"\n")
        tmpDir.resolve("middle.req1.kts").writeText("@file:Import(\"leaf.req1.kts\")\nval middle = \"middle-\" + leaf\n")
        tmpDir.resolve("main.req1.kts").writeText(
            "@file:Import(\"middle.req1.kts\", \"middle.req1.kts\")\n\"\$middle,\$fromText,\$fromNullId,\$fromVirtual\"\n"
        )
        val textImport = StringScriptSource("val fromText = \"text\"\n", "text.req1.kts", "memory:/text.req1.kts")
        val nullIdImport = object : SourceCode {
            override val text = "val fromNullId = \"nullId\"\n"
            override val name = "nullId.req1.kts"
            override val locationId: String? = null
        }
        val definition = ScriptDefinition.FromConfigurations(
            ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration),
            ScriptCompilationConfiguration(TestScriptWithRequireConfiguration) {
                refineConfiguration {
                    beforeCompiling { context ->
                        if (context.script.name != "main.req1.kts") return@beforeCompiling context.compilationConfiguration.asSuccess()
                        // a virtual file without a copy on the disk, as IntelliJ supplies
                        val virtualImport = VirtualFileScriptSource(
                            ScriptLightVirtualFile("virtual.req1.kts", "/no-such-dir/virtual.req1.kts", "val fromVirtual = \"virtual\"\n")
                        )
                        context.compilationConfiguration.with {
                            importScripts.append(textImport, nullIdImport, virtualImport)
                        }.asSuccess()
                    }
                }
            },
            null
        )

        val compiledScript = compileScriptWithDefinition(tmpDir.resolve("main.req1.kts"), definition).valueOrThrow()
        val evaluationResult = runBlocking { BasicJvmScriptEvaluator()(compiledScript, ScriptEvaluationConfiguration()) }.valueOrThrow()
        assertEquals("middle-leaf,text,nullId,virtual", (evaluationResult.returnValue as ResultValue.Value).value)
    }

    @Test
    fun testImportedLightVirtualFileWithOriginalFile(@TempDir tmpDir: File) {
        tmpDir.resolve("main.req1.kts").writeText("fromLight\n")
        val result = compileAndEvaluateWithImports(tmpDir.resolve("main.req1.kts")) {
            val lightFile = ScriptLightVirtualFile("light.req1.kts", "/mem/light.req1.kts", "val fromLight = 1\n")
            lightFile.originalFile = ScriptLightVirtualFile("orig.req1.kts", "/mem/orig.req1.kts", "val fromOrig = 2\n")
            listOf(VirtualFileScriptSource(lightFile))
        }
        assertEquals(1, result.valueOrThrow())
    }

    @Test
    fun testUnnamedStringImportsWithCollidingHashCodes(@TempDir tmpDir: File) {
        val firstText = "val xAa = 1\n"
        val secondText = "val xBB = 1\n"
        assertEquals(firstText.hashCode(), secondText.hashCode())
        tmpDir.resolve("main.req1.kts").writeText("xAa + xBB\n")
        val result = compileAndEvaluateWithImports(tmpDir.resolve("main.req1.kts")) {
            listOf(firstText.toScriptSource(), secondText.toScriptSource())
        }
        assertEquals(2, result.valueOrThrow())
    }

    private fun compileAndEvaluateWithImports(script: File, imports: () -> List<SourceCode>): ResultWithDiagnostics<Any?> {
        val definition = ScriptDefinition.FromConfigurations(
            ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration),
            ScriptCompilationConfiguration(TestScriptWithRequireConfiguration) {
                refineConfiguration {
                    beforeCompiling { context ->
                        if (context.script.name != script.name) return@beforeCompiling context.compilationConfiguration.asSuccess()
                        context.compilationConfiguration.with {
                            importScripts.append(imports())
                        }.asSuccess()
                    }
                }
            },
            null
        )
        return compileScriptWithDefinition(script, definition).onSuccess { compiledScript ->
            runBlocking { BasicJvmScriptEvaluator()(compiledScript, ScriptEvaluationConfiguration()) }
        }.onSuccess { evaluationResult ->
            (evaluationResult.returnValue as ResultValue.Value).value.asSuccess()
        }
    }

    private val defaultDefinition = ScriptDefinition.getDefault(defaultJvmScriptingHostConfiguration)

    // the script classes see only the script's own dependencies, not the test's class loader
    private val isolatedEvaluationConfiguration = defaultDefinition.evaluationConfiguration.with {
        jvm {
            baseClassLoader(null)
        }
    }

    private fun compileCompiledScript(
        scriptPath: String,
        definition: ScriptDefinition = defaultDefinition,
        messageCollector: MessageCollector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_FULL_PATHS, false),
        outputDirectory: File? = null,
    ): ResultWithDiagnostics<CompiledScript> {
        val source =
            ForTestCompileRuntime.transformTestDataPath("plugins/scripting/scripting-tests/testData/host/compiler/$scriptPath")
                .toScriptSource()
        val compileResult = compileWithCliConfiguration(source, definition, messageCollector, outputDirectory)
        for (report in compileResult.reports) {
            messageCollector.reporter(report.severity, report.render(withSeverity = false))
        }
        return compileResult
    }

    private fun compileScript(scriptPath: String): Class<*>? {
        val messageCollector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_FULL_PATHS, false)
        return try {
            val compiledScript = compileCompiledScript(scriptPath, messageCollector = messageCollector).valueOrNull()
                ?: return null
            runBlocking {
                compiledScript.getClass(isolatedEvaluationConfiguration).valueOrNull()?.java
            }
        } catch (e: CompilationException) {
            messageCollector.report(
                CompilerMessageSeverity.EXCEPTION, OutputMessageUtil.renderException(e),
                MessageUtil.psiElementToMessageLocation(e.element)
            )
            null
        } catch (t: Throwable) {
            MessageCollectorUtil.reportException(messageCollector, t)
            throw t
        }
    }

    private fun scriptClass(compiledScript: CompiledScript): Class<*> = runBlocking {
        compiledScript.getClass(isolatedEvaluationConfiguration).valueOrThrow().java
    }

    private fun compileScriptWithDefinition(
        scriptFile: File,
        definition: ScriptDefinition = ScriptDefinition.FromTemplate(
            ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration),
            TestScriptWithRequire::class,
            ScriptDefinition::class
        ),
    ): ResultWithDiagnostics<CompiledScript> =
        compileWithCliConfiguration(
            scriptFile.toScriptSource(),
            definition,
            PrintingMessageCollector(System.err, MessageRenderer.PLAIN_FULL_PATHS, false)
        )

    /**
     * Compiles the [script] as the CLI does: the [definition] and the scripting plugin are registered in a compiler configuration with
     * the full JDK and the Kotlin runtime on the classpath.
     */
    private fun compileWithCliConfiguration(
        script: SourceCode,
        definition: ScriptDefinition,
        messageCollector: MessageCollector,
        outputDirectory: File? = null,
    ): ResultWithDiagnostics<CompiledScript> {
        val rootDisposable = Disposer.newDisposable("Disposable for ${ScriptTest::class.simpleName}")
        try {
            val configuration = KotlinTestUtils.newConfiguration(ConfigurationKind.ALL, TestJdkKind.FULL_JDK)
            configuration.updateWithBaseCompilerArguments()
            @OptIn(MessageCollectorAccess::class) // write access
            configuration.messageCollector = messageCollector
            if (outputDirectory != null) {
                configuration.outputDirectory = outputDirectory
            }
            configuration.add(ScriptingConfigurationKeys.SCRIPT_DEFINITIONS, definition)
            configuration.useFir = true

            loadScriptingPlugin(configuration, rootDisposable)
            configuration.tryApplyPluginConfigurationUpdates(rootDisposable)

            val scriptDefinition = configuration.getCompilerExtensions(ScriptDefinitionProvider).first().findDefinition(script)!!
            return JvmCompilerEnvironmentFactory(configuration).use {
                ScriptJvmK2CompilerWithEnvironmentFactory(it).compile(script, scriptDefinition.compilationConfiguration)
            }
        } finally {
            Disposer.dispose(rootDisposable)
        }
    }
}

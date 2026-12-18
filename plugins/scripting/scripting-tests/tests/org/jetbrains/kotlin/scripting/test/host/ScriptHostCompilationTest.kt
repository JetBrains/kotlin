/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.host

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.TEST_ONLY_PROJECT_CONFIGURATION_CALLBACK
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.useFir
import org.jetbrains.kotlin.script.loadScriptingPlugin
import org.jetbrains.kotlin.scripting.test.CapturedHostProperties
import org.jetbrains.kotlin.scripting.test.TestDisposable
import org.jetbrains.kotlin.scripting.test.TestTemplateHostConfiguration
import org.jetbrains.kotlin.scripting.test.captureHostConfigurationOnRefinement
import org.jetbrains.kotlin.scripting.test.overriddenHostProperty
import org.jetbrains.kotlin.scripting.test.updateWithBaseCompilerArguments
import org.jetbrains.kotlin.scripting.compiler.test.TestScriptWithRequire
import org.jetbrains.kotlin.scripting.test.captureOut
import org.jetbrains.kotlin.scripting.test.compileAndExecuteScript
import org.jetbrains.kotlin.scripting.configuration.ScriptingConfigurationKeys
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerFromEnvironment
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerImpl
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerIsolated
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptDiagnosticsMessageCollector
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.convertScriptToFir
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.createIsolatedCompilerState
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestJdkKind
import org.jetbrains.kotlin.test.testFramework.RunAll
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.jetbrains.kotlin.utils.PathUtil
import java.io.File
import java.nio.file.Files
import kotlin.reflect.KClass
import kotlin.script.experimental.annotations.KotlinScript
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.configurationDependencies
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.JvmDependency
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.test.*

private const val testDataPath = "plugins/scripting/scripting-tests/testData/host/cliCompilation"

@MustRunAlways
class ScriptHostCompilationTest {
    private val testRootDisposable: Disposable = TestDisposable("${ScriptHostCompilationTest::class.simpleName}.testRootDisposable")

    @AfterTest
    fun tearDown() {
        RunAll(
            { Disposer.dispose(testRootDisposable) },
        )
    }

    @Test
    fun testPrerequisites() {
        assertTrue(thisClasspath.isNotEmpty())
    }

    @Test
    fun testSimpleScript() {
        val out = checkRun("hello.kts")
        assertEquals("Hello from basic script!", out)
    }

    @Test
    fun testEmptyScript() {
        val emptyFile = Files.createTempFile("empty",".kts").toFile()
        try {
            assertTrue(
                emptyFile.exists() && emptyFile.isFile && emptyFile.length() == 0L,
                "Script file is not empty"
            )
            checkRun(emptyFile)
        } finally {
            emptyFile.delete()
        }
    }

    @Test
    fun testSimpleScriptWithArgs() {
        val out = checkRun("hello_args.kts", listOf("kotlin"))
        assertEquals("Hello, kotlin!", out)
    }

    @Test
    fun testScriptWithRequire() {
        val out = checkRun("hello.req1.kts", scriptDef = TestScriptWithRequire::class)
        assertEquals("Hello from required!", out)
    }

    @Test
    fun testHostDefinitionIsRegisteredOnceInIsolatedState() {
        val disposable = Disposer.newDisposable("host definition registration test")
        try {
            lateinit var compilerConfiguration: CompilerConfiguration
            val state = createIsolatedCompilerState(
                ScriptDiagnosticsMessageCollector(null), disposable, ScriptCompilationConfiguration {}, defaultJvmScriptingHostConfiguration
            ) { compilerConfiguration = this }

            assertEquals(
                1,
                compilerConfiguration.getList(ScriptingConfigurationKeys.SCRIPT_DEFINITIONS)
                    .count { it.compilationConfiguration == state.baseScriptCompilationConfiguration },
            )
        } finally {
            ApplicationManager.getApplication().runWriteAction { Disposer.dispose(disposable) }
        }
    }

    @Test
    fun testIsolatedStateCompilationCreatesNoProjectEnvironment() {
        val disposable = Disposer.newDisposable("isolated state compilation without project test")
        try {
            var projectCreated = false
            val state = createIsolatedCompilerState(
                ScriptDiagnosticsMessageCollector(null), disposable, ScriptCompilationConfiguration {}, defaultJvmScriptingHostConfiguration
            ) {
                put(TEST_ONLY_PROJECT_CONFIGURATION_CALLBACK) { projectCreated = true }
            }

            ScriptJvmK2CompilerImpl(state, SourceCode::convertScriptToFir)
                .compile("val x = 1".toScriptSource())
                .valueOrThrow()

            assertFalse(projectCreated)
        } finally {
            ApplicationManager.getApplication().runWriteAction { Disposer.dispose(disposable) }
        }
    }

    @Test
    fun testExplicitHostConfigurationWinsInK2Proxies() {
        val explicitHostConfiguration = ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration) {
            overriddenHostProperty("explicit")
        }

        val isolatedCaptured = CapturedHostProperties()
        ScriptJvmK2CompilerIsolated(explicitHostConfiguration).compile(
            hostConfigurationTestScript,
            hostConfigurationTestCompilationConfiguration(thisClasspath, isolatedCaptured)
        ).valueOrThrow()
        assertEquals("explicit", isolatedCaptured.overriddenHostProperty)
        assertEquals("template-only", isolatedCaptured.templateOnlyHostProperty)

        val fromEnvironmentCaptured = CapturedHostProperties()
        val compiler = ScriptJvmK2CompilerFromEnvironment(createEnvironment(), explicitHostConfiguration)
        compiler.compile(
            hostConfigurationTestScript,
            hostConfigurationTestCompilationConfiguration(thisClasspath, fromEnvironmentCaptured)
        ).valueOrThrow()
        assertEquals("explicit", fromEnvironmentCaptured.overriddenHostProperty)
        assertEquals("template-only", fromEnvironmentCaptured.templateOnlyHostProperty)
    }

    @Test
    fun testScriptDefinitionHostConfigurationOverridesBaseForTemplate() {
        val baseHostConfiguration = ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration) {
            overriddenHostProperty("base")
        }
        val definition = ScriptDefinition.FromTemplate(
            baseHostConfiguration,
            HostConfigurationTestScript::class,
            ScriptDefinition::class,
        )

        assertEquals("template", definition.hostConfiguration.get(ScriptingHostConfiguration.overriddenHostProperty))
    }

    private val thisClasspath = listOf(PathUtil.getResourcePathForClass(ScriptHostCompilationTest::class.java))

    private fun createEnvironment(): KotlinCoreEnvironment {
        val collector = MessageCollectorImpl()
        val configuration = KotlinTestUtils.newConfiguration(ConfigurationKind.NO_KOTLIN_REFLECT, TestJdkKind.FULL_JDK).apply {
            useFir = true
            updateWithBaseCompilerArguments()
            @OptIn(MessageCollectorAccess::class) // write access
            this.messageCollector = collector
            loadScriptingPlugin(this, testRootDisposable)
        }
        @OptIn(CoreEnvironmentDeprecation::class)
        return KotlinCoreEnvironment.create(testRootDisposable, configuration)
    }

    private fun runCompiler(
        script: File,
        args: List<String> = emptyList(),
        scriptDef: KClass<*>? = null,
        classpath: List<File> = emptyList()
    ): Pair<ExitCode, MessageCollector> {

        val collector = MessageCollectorImpl()

        val configuration = KotlinTestUtils.newConfiguration(ConfigurationKind.NO_KOTLIN_REFLECT, TestJdkKind.FULL_JDK).apply {
            useFir = true
            parseTreeKind = PsiParseTreeKind // `ScriptJvmCompilerFromEnvironment` builds FIR from PSI files, KT-91411
            updateWithBaseCompilerArguments()
            @OptIn(MessageCollectorAccess::class) // write access
            this.messageCollector = collector
            if (scriptDef != null) {
                val hostConfiguration = ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration) {
                    // an empty dependency would make the host classloader parentless, so the definition's annotation classes
                    // would not be loadable during the configuration refinement
                    if (classpath.isNotEmpty()) {
                        configurationDependencies(JvmDependency(classpath))
                    }
                }
                add(
                    ScriptingConfigurationKeys.SCRIPT_DEFINITIONS,
                    ScriptDefinition.FromTemplate(hostConfiguration, scriptDef, ScriptDefinition::class)
                )
            }
            loadScriptingPlugin(this, testRootDisposable)
        }

        @OptIn(CoreEnvironmentDeprecation::class)
        val environment = KotlinCoreEnvironment.create(testRootDisposable, configuration)

        return compileAndExecuteScript(script.toScriptSource(), environment, args) to collector
    }

    private fun checkRun(
        scriptFileName: String,
        args: List<String> = emptyList(),
        scriptDef: KClass<*>? = null,
        classpath: List<File> = emptyList()
    ): String = checkRun(ForTestCompileRuntime.transformTestDataPath(testDataPath + File.separator + scriptFileName), args, scriptDef, classpath)

    private fun checkRun(
        scriptFile: File,
        args: List<String> = emptyList(),
        scriptDef: KClass<*>? = null,
        classpath: List<File> = emptyList()
    ): String =
        captureOut {
            val res = runCompiler(scriptFile, args, scriptDef, classpath)
            val resMessage = lazy {
                "Compilation results:\n" + res.second.toString()
            }
            assertEquals(ExitCode.OK, res.first, resMessage.value)
            assertFalse(res.second.hasErrors(), resMessage.value)
        }
}

private fun hostConfigurationTestCompilationConfiguration(
    classpath: List<File>,
    captured: CapturedHostProperties,
): ScriptCompilationConfiguration {
    val templateConfiguration = ScriptDefinition.FromTemplate(
        defaultJvmScriptingHostConfiguration,
        HostConfigurationTestScript::class,
        ScriptDefinition::class,
    ).compilationConfiguration
    return templateConfiguration.with {
        dependencies(JvmDependency(classpath))
        captureHostConfigurationOnRefinement(captured)
    }
}

private val hostConfigurationTestScript = "42".toScriptSource()

@KotlinScript(
    fileExtension = "hostconfiguration.kts",
    hostConfiguration = TestTemplateHostConfiguration::class,
)
abstract class HostConfigurationTestScript

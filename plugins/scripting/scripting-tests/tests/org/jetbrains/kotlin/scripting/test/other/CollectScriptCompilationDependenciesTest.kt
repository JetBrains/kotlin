/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.other

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.KtIoFileSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.cli.common.additionalSourceFilesInput
import org.jetbrains.kotlin.cli.common.allFiles
import org.jetbrains.kotlin.cli.common.collectSources
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoot
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.toVfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoots
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.fir.extensions.AdditionalSourceFilesInput
import org.jetbrains.kotlin.script.loadScriptingPlugin
import org.jetbrains.kotlin.scripting.compiler.plugin.fir.CollectAdditionalScriptSourcesExtension
import org.jetbrains.kotlin.scripting.compiler.test.TestScriptWithRequire
import org.jetbrains.kotlin.scripting.configuration.ScriptingConfigurationKeys
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.test.TestDisposable
import org.jetbrains.kotlin.scripting.test.updateWithBaseCompilerArguments
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestJdkKind
import org.jetbrains.kotlin.test.testFramework.RunAll
import org.jetbrains.kotlin.utils.PathUtil
import java.io.File
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.dependencies
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.jvm.JvmDependencyFromClassLoader
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val testDataPath = "plugins/scripting/scripting-tests/testData/other/collectDependencies"

class CollectScriptCompilationDependenciesTest {
    private val testRootDisposable: Disposable =
        TestDisposable("${CollectScriptCompilationDependenciesTest::class.simpleName}.testRootDisposable")

    @AfterTest
    fun tearDown() {
        RunAll(
            { Disposer.dispose(testRootDisposable) }
        )
    }

    @Test
    fun testCascadeImport() {
        runTest("imp_imp_leaf.req1.kts", listOf("imp_leaf.req1.kts", "leaf.req1.kts"))
    }

    @Test
    fun testCascadeImportWithClassLoaderDependency() {
        runTest("imp_imp_leaf.req1.kts", listOf("imp_leaf.req1.kts", "leaf.req1.kts"), useClassLoaderDependency = true)
    }

    @Test
    fun testImportOutsideOfSourceRootIsCollectedByPathForTreeBasedParseKinds() {
        val tempDir = createTempDirectory("importOutsideOfSourceRoot").toFile()
        try {
            val srcDir = File(tempDir, "src").apply { mkdirs() }
            File(srcDir, "main.req1.kts").writeText("@file:Import(\"../lib/leaf.req1.kts\")\n")
            File(tempDir, "lib").apply { mkdirs() }.resolve("leaf.req1.kts").writeText("// nothing\n")

            // The tree-based parse kinds collect the sources by path, without VirtualFiles; imported scripts must follow
            val sources = collectScriptSources(srcDir.path, parseTreeKind = LightTreeParseTreeKind)
            assertContentEquals(listOf("leaf.req1.kts", "main.req1.kts"), sources.map { it.name }.sorted())
            assertTrue(sources.all { it is KtIoFileSourceFile }, "expected KtIoFileSourceFile sources, got $sources")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testImportTwice() {
        runTest("imp_leaf_twice.req1.kts", listOf("leaf.req1.kts"))
    }

    @Test
    fun testImportDiamond() {
        runTest("imp_leaf_and_imp_imp_leaf.req1.kts", listOf("imp_leaf.req1.kts", "leaf.req1.kts"))
    }

    @Test
    fun testDirectImportCycle() {
        runTest("imp_self.req1.kts", emptyList())
    }

    @Test
    fun testIndirectImportCycle() {
        runTest("imp_cycle_1.req1.kts", listOf("imp_cycle_2.req1.kts"))
    }

    @Test
    fun testImportWithDependenciesAdded() {
        runTest(
            "imp_leaf_with_deps.req1.kts",
            listOf("leaf_with_deps_1.req1.kts", "leaf_with_deps_2.req1.kts"),
            listOf(File("someDependency1.jar"), File("someDependency2.jar"))
        )
    }

    private fun runTest(
        scriptFile: String,
        expectedDependencies: List<String>,
        classPath: List<File> = emptyList(),
        useClassLoaderDependency: Boolean = false,
    ) {
        val updatedClasspath = mutableListOf<Path>()
        val script = ForTestCompileRuntime.transformTestDataPath(testDataPath + File.separator + scriptFile).toPath()
        val sources = collectImportedScriptSources(script, useClassLoaderDependency, updatedClasspath)

        val expectedSources = (expectedDependencies + scriptFile).sorted()
        val actualSources = sources.map { it.name }.sorted()

        assertContentEquals(expectedSources, actualSources)

        if (classPath.isNotEmpty()) {
            val expectedClasspath = classPath.map(File::toPath)
            assertTrue(updatedClasspath.containsAll(expectedClasspath), "expect that $updatedClasspath contains $expectedClasspath")
        }
    }

    private fun collectScriptSources(
        sourceRoot: String,
        useClassLoaderDependency: Boolean = false,
        parseTreeKind: ParseTreeKind? = null,
    ): List<KtSourceFile> {
        val environment = createEnvironment(sourceRoot, useClassLoaderDependency, parseTreeKind)
        return collectSources(environment.configuration, environment.toVfsBasedProjectEnvironment()).allFiles
    }

    /** Runs the scripting source collector on [script] alone, recording the classpath it adds instead of growing the real one. */
    private fun collectImportedScriptSources(
        script: Path,
        useClassLoaderDependency: Boolean,
        updatedClasspath: MutableList<Path>,
    ): List<KtSourceFile> {
        val environment = createEnvironment(script.toString(), useClassLoaderDependency, parseTreeKind = null)
        val baseInput = environment.toVfsBasedProjectEnvironment().additionalSourceFilesInput(environment.configuration)
        val input = object : AdditionalSourceFilesInput by baseInput {
            override fun updateClasspath(classpath: List<Path>) {
                updatedClasspath.addAll(classpath)
            }
        }
        val scriptSource = assertNotNull(input.findSourceFile(script), "no source file for $script")
        return CollectAdditionalScriptSourcesExtension().collectSources(input, listOf(scriptSource)).toList()
    }

    @OptIn(CoreEnvironmentDeprecation::class)
    private fun createEnvironment(
        sourceRoot: String,
        useClassLoaderDependency: Boolean,
        parseTreeKind: ParseTreeKind?,
    ): KotlinCoreEnvironment {
        val configuration = KotlinTestUtils.newConfiguration(ConfigurationKind.NO_KOTLIN_REFLECT, TestJdkKind.MOCK_JDK).apply {
            updateWithBaseCompilerArguments()
            add(
                ScriptingConfigurationKeys.SCRIPT_DEFINITIONS,
                createScriptDefinition(useClassLoaderDependency)
            )

            addJvmClasspathRoots(listOf(PathUtil.getResourcePathForClass(TestScriptWithRequire::class.java)))
            addKotlinSourceRoot(sourceRoot)
            put(CommonConfigurationKeys.ALLOW_ANY_SCRIPTS_IN_SOURCE_ROOTS, true)
            parseTreeKind?.let { this.parseTreeKind = it }

            loadScriptingPlugin(this, testRootDisposable)
        }

        return KotlinCoreEnvironment.create(testRootDisposable, configuration)
    }

    private fun createScriptDefinition(useClassLoaderDependency: Boolean): ScriptDefinition {
        val baseDefinition = ScriptDefinition.FromTemplate(
            ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration),
            TestScriptWithRequire::class,
            ScriptDefinition::class
        )
        if (!useClassLoaderDependency) return baseDefinition

        val compilationConfiguration = ScriptCompilationConfiguration(baseDefinition.compilationConfiguration) {
            this[ScriptCompilationConfiguration.dependencies] =
                listOf(JvmDependencyFromClassLoader { TestScriptWithRequire::class.java.classLoader })
        }
        return ScriptDefinition.FromConfigurations(
            baseDefinition.hostConfiguration,
            compilationConfiguration,
            baseDefinition.evaluationConfiguration,
        )
    }
}

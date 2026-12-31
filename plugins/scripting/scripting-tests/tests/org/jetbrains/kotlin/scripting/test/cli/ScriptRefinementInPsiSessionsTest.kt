/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.cli

import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirFileChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter
import org.jetbrains.kotlin.fir.syntax.parseTreeKind
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptRefinedCompilationConfigurationCacheImpl
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptPsiSupport
import org.jetbrains.kotlin.scripting.compiler.plugin.services.FirScriptDefinitionProviderService
import org.jetbrains.kotlin.scripting.compiler.plugin.services.scriptDefinitionProviderService
import org.jetbrains.kotlin.scripting.resolve.toScriptSource
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.compilerOptions
import kotlin.script.experimental.api.valueOrThrow
import kotlin.script.experimental.host.with
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCompilerApi::class)
class ScriptRefinementInPsiSessionsTest {
    @TempDir
    lateinit var tmpdir: File

    @Test
    fun testWithoutPsiSupport() {
        doTest(withPsiSupport = false)
    }

    @Test
    fun testWithPsiSupport() {
        doTest(withPsiSupport = true)
    }

    private fun doTest(withPsiSupport: Boolean) {
        val script = tmpdir.resolve("script.main.kts").apply { writeText("@file:CompilerOptions(\"-nowarn\")\nval x = 1\n") }
        val pluginDirectory = tmpdir.resolve("plugin")
        pluginDirectory.resolve("META-INF/services/${CompilerPluginRegistrar::class.java.name}").apply {
            parentFile.mkdirs()
            writeText(PsiParseTreeKindRegistrar::class.java.name)
        }
        val classpath = System.getProperty("java.class.path").split(File.pathSeparator)
        val classpathWithoutPsiSupport = classpath.filterNot { "scripting-compiler-psi" in it }
        assertTrue(classpathWithoutPsiSupport.size < classpath.size, "No scripting PSI support in $classpath")

        val systemProperties = System.getProperties().stringPropertyNames()
            .filter { it.startsWith("kotlin.") || it.startsWith("idea.") }
            .map { "-D$it=${System.getProperty(it)}" }
        val arguments = systemProperties + listOf(
            "-cp", (if (withPsiSupport) classpath else classpathWithoutPsiSupport).joinToString(File.pathSeparator),
            ScriptRefinementInPsiSessionsMain::class.java.name,
            K2JVMCompilerArguments::pluginClasspaths.cliArgument(pluginDirectory.absolutePath),
            K2JVMCompilerArguments::classpath.cliArgument, ForTestCompileRuntime.mainKtsJar().path,
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.resolve("out").path,
            K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
            script.path,
        )
        val argFile = tmpdir.resolve("child.args").apply {
            writeText(arguments.joinToString("\n") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" })
        }
        val outputFile = tmpdir.resolve("child.out")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(java, "@${argFile.path}").redirectErrorStream(true).redirectOutput(outputFile).start()
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly().waitFor()
            error("The child JVM did not finish:\n${outputFile.readText()}")
        }
        val output = outputFile.readText()
        assertTrue("psiSession=true, compilerOptions=[-nowarn]" in output, output)
        assertEquals("exitCode=OK, psiSupport=$withPsiSupport", output.lines().last { it.isNotBlank() }, output)
    }
}

object ScriptRefinementInPsiSessionsMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val exitCode = K2JVMCompiler().exec(System.out, *args)
        println("exitCode=$exitCode, psiSupport=${ScriptPsiSupport.instance != null}")
    }
}

/** Loaded by the child JVM from a plugin classpath with only the service file. */
@OptIn(ExperimentalCompilerApi::class, K1Deprecation::class)
class PsiParseTreeKindRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String get() = "scriptRefinementInPsiSessionsTest"
    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        CompilerConfigurationExtension.registerExtension(object : CompilerConfigurationExtension {
            override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {
                configuration.parseTreeKind = PsiParseTreeKind
            }
        })
        FirExtensionRegistrarAdapter.registerExtension(object : FirExtensionRegistrar() {
            override fun ExtensionRegistrarContext.configurePlugin() {
                +::RefinementInCheckers
            }
        })
    }

    private class RefinementInCheckers(session: FirSession) : FirAdditionalCheckersExtension(session) {
        override val declarationCheckers: DeclarationCheckers = object : DeclarationCheckers() {
            override val fileCheckers: Set<FirFileChecker> = setOf(RefinementChecker)
        }
    }

    private object RefinementChecker : FirFileChecker(MppCheckerKind.Common) {
        context(context: CheckerContext, reporter: DiagnosticReporter)
        override fun check(declaration: FirFile) {
            val session = context.session
            // the configuration refined during the source collection is cached in the original host configuration
            val hostConfiguration = session.scriptDefinitionProviderService!!.hostConfiguration.with {
                scriptRefinedCompilationConfigurationsCache(ScriptRefinedCompilationConfigurationCacheImpl())
            }
            val refined = FirScriptDefinitionProviderService(session) { hostConfiguration }
                .getRefinedConfiguration(declaration.sourceFile!!.toScriptSource())!!.valueOrThrow()
            println(
                "psiSession=${session.parseTreeKind.isPsi}, " +
                        "compilerOptions=${refined[ScriptCompilationConfiguration.compilerOptions]}"
            )
        }
    }
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.cli

import com.intellij.openapi.util.SystemInfo
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.common.environment.setIdeaIoUseFallback
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime.runtimeJarForTests
import org.jetbrains.kotlin.scripting.test.captureOutErrRet
import org.jetbrains.kotlin.scripting.test.runWithK2JVMCompiler
import org.jetbrains.kotlin.scripting.test.runWithKotlinc
import org.jetbrains.kotlin.scripting.test.withTempDir
import org.jetbrains.kotlin.test.runners.codegen.TestScriptWithNonKtsExtension
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Execution(ExecutionMode.SAME_THREAD)
class ScriptingWithCliCompilerTest {

    companion object {
        val TEST_DATA_DIR: String = ForTestCompileRuntime.transformTestDataPath("plugins/scripting/scripting-tests/testData/cli/scripting-compiler").path
        val SIMPLE_TEST_SCRIPT = "$TEST_DATA_DIR/compiler/mixedCompilation/simpleScript.main.kts"
    }

    init {
        setIdeaIoUseFallback()
    }

    @Test
    fun testResultValue() {
        runWithK2JVMCompiler("$TEST_DATA_DIR/integration/intResult.kts", listOf("10"))
    }

    @Test
    fun testResultValueViaKotlinc() {
        runWithKotlinc("$TEST_DATA_DIR/integration/intResult.kts", listOf("10"))
    }

    @Test
    fun testStandardScriptWithDeps() {
        runWithK2JVMCompiler(
            "$TEST_DATA_DIR/integration/withDependencyOnCompileClassPath.kts", listOf("Hello from standard kts!"),
            classpath = getMainKtsClassPath()
        )
    }

    @Test
    fun testCompileMainKtsWithDependsOn() {
        withTempDir { tmpdir ->
            runWithK2JVMCompiler(
                arrayOf(
                    K2JVMCompilerArguments::destination.cliArgument,
                    tmpdir.absolutePath,
                    K2JVMCompilerArguments::classpath.cliArgument,
                    (getMainKtsClassPath() + ForTestCompileRuntime.scriptingTestsRuntimeClasspathForTests()).joinToString(File.pathSeparator),
                    K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                    "$TEST_DATA_DIR/integration/hello-resolve-junit.main.kts",
                ),
            )
        }
    }

    @Test
    fun testStandardScriptWithDepsViaKotlinc() {
        runWithKotlinc(
            "$TEST_DATA_DIR/integration/withDependencyOnCompileClassPath.kts", listOf("Hello from standard kts!"),
            classpath = getMainKtsClassPath()
        )
    }

    @Test
    fun testExpression() {
        runWithK2JVMCompiler(
            arrayOf(
                "-expression",
                "val x = 7; println(x * 6); for (arg in args) println(arg)",
                "--",
                "hi",
                "there"
            ),
            listOf("42", "hi", "there")
        )
    }

    @Test
    fun testExpressionAsMainKts() {
        // testing that without specifying default to .main.kts, the annotation is unresolved
        runWithK2JVMCompiler(
            arrayOf(
                K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator),
                "-expression=@file:CompilerOptions(\"-Xunknown1\")"
            ),
            expectedExitCode = 1,
            expectedSomeErrPatterns = listOf(
                "unresolved reference\\W*CompilerOptions"
            ),
        )
        runWithK2JVMCompiler(
            arrayOf(
                K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator),
                K2JVMCompilerArguments::defaultScriptExtension.cliArgument(".main.kts"),
                "-expression=@file:CompilerOptions(\"-Xunknown1\")"
            ),
            expectedExitCode = 0,
        )
    }

    @Test
    fun testScriptAsMainKts() {
        val scriptFile = Files.createTempFile("someScript", "").toFile()
        scriptFile.writeText("@file:CompilerOptions(\"-abracadabra\")\n42")

        // testing that without specifying default to .main.kts the script with extension .txt is not recognized
        runWithK2JVMCompiler(
            arrayOf(
                K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator),
                "-P",
                "plugin:kotlin.scripting:disable-script-compilation-cache=true",
                K2JVMCompilerArguments::script.cliArgument,
                scriptFile.path
            ),
            expectedExitCode = 1,
            expectedSomeErrPatterns = listOf(
                "unrecognized script type: someScript.+"
            )
        )
        runWithK2JVMCompiler(
            arrayOf(
                K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator),
                K2JVMCompilerArguments::defaultScriptExtension.cliArgument(".main.kts"),
                "-P",
                "plugin:kotlin.scripting:disable-script-compilation-cache=true",
                K2JVMCompilerArguments::script.cliArgument,
                scriptFile.path
            ),
            expectedExitCode = 1,
            expectedSomeErrPatterns = listOf(
                "error: invalid argument: '-abracadabra'."
            )
        )
        runWithK2JVMCompiler(
            arrayOf(
                K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator),
                K2JVMCompilerArguments::defaultScriptExtension.cliArgument("main.kts"),
                "-P",
                "plugin:kotlin.scripting:disable-script-compilation-cache=true",
                K2JVMCompilerArguments::script.cliArgument,
                scriptFile.path
            ),
            expectedExitCode = 1,
            expectedSomeErrPatterns = listOf(
                "error: invalid argument: '-abracadabra'."
            )
        )
    }

    @Test
    fun testExpressionWithComma() {
        runWithK2JVMCompiler(
            arrayOf(
                "-expression",
                "listOf(1,2)"
            ),
            listOf("\\[1, 2\\]"),
        )
    }

    @Test
    fun testJdkModules() {
        // actually tests anything on JDKs 9+, on pre-9 it always works because JDK is not modularized anyway
        runWithKotlinc(
            arrayOf(
                "-Xadd-modules=java.sql",
                "-expression",
                "println(javax.sql.DataSource::class.java)"
            ),
            listOf("interface javax.sql.DataSource")
        )
    }

    @Test
    fun testExceptionWithCause() {
        val [_, err, _] = captureOutErrRet {
            CLICompiler.doMainNoExit(
                K2JVMCompiler(),
                arrayOf(
                    K2JVMCompilerArguments::script.cliArgument,
                    "$TEST_DATA_DIR/integration/exceptionWithCause.kts"
                )
            )
        }
        val filteredErr = err.linesSplitTrim().filterNot { it.startsWith("WARN: ") }
        assertContentEquals(
            """
                java.lang.Exception: Top
	                    at ExceptionWithCause.<init>(exceptionWithCause.kts:8)
                Caused by: java.lang.Exception: Oh no
	                    at ExceptionWithCause.<init>(exceptionWithCause.kts:5)
                Caused by: java.lang.Exception: Error!
	                    at ExceptionWithCause.<init>(exceptionWithCause.kts:3)
            """.trimIndent().linesSplitTrim(),
            filteredErr
        )
    }

    @Test
    fun testAccessRegularSourceFromScript() {
        withTempDir { tmpdir ->
            val scriptPath = "$TEST_DATA_DIR/compiler/mixedCompilation/scriptAccessingNonScript.main.kts"
            val ret =
                CLICompiler.doMainNoExit(
                    K2JVMCompiler(),
                    arrayOf(
                        "-P", "plugin:kotlin.scripting:disable-script-definitions-autoloading=true",
                        K2JVMCompilerArguments::classpath.cliArgument, (getMainKtsClassPath() + runtimeJarForTests()).joinToString(File.pathSeparator),
                        K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
                        K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                        K2JVMCompilerArguments::verbose.cliArgument,
                        K2JVMCompilerArguments::noStdlib.cliArgument,
                        "$TEST_DATA_DIR/compiler/mixedCompilation/nonScript.kt",
                        scriptPath,
                    )
                )
            assertEquals(ExitCode.OK.code, ret.code)
            val [out, _, _] = captureOutErrRet {
                val cl = URLClassLoader((getMainKtsClassPath() + tmpdir).map { it.toURI().toURL() }.toTypedArray())
                val klass = cl.loadClass("ScriptAccessingNonScript_main")
                val ctor = klass.constructors.single()
                ctor.newInstance(arrayOf<String>(), File(scriptPath))
            }
            assertEquals("OK", out.trim())
        }
    }

    @Test
    fun testAccessScriptFromRegularSource() {
        withTempDir { tmpdir ->
            val [_, err, ret] = captureOutErrRet {
                CLICompiler.doMainNoExit(
                    K2JVMCompiler(),
                    arrayOf(
                        "-P", "plugin:kotlin.scripting:disable-script-definitions-autoloading=true",
                        K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator), K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
                        K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                        K2JVMCompilerArguments::verbose.cliArgument,
                        "$TEST_DATA_DIR/compiler/mixedCompilation/nonScriptAccessingScript.kt",
                        SIMPLE_TEST_SCRIPT
                    )
                )
            }
            assertTrue(err.contains("error: unresolved reference 'SimpleScript_main'"), "Expecting an error about unresolved 'SimpleScript_main', got:\n$err")
            assertTrue(err.contains("error: unresolved reference 'ok'"), "Expecting an error about unresolved 'ok', got:\n$err")
            assertEquals(ExitCode.COMPILATION_ERROR.code, ret.code)
        }
    }

    @Test
    fun testScriptSortedBeforeSourcesInDefinitionPackage() {
        withTempDir { tmpdir ->
            // The script's path sorts before the sources, so its definition (and base class) is processed first
            val script = File(tmpdir, "aaa/script.main.kts").apply {
                parentFile.mkdirs()
                writeText("println(\"OK\")\n")
            }
            val sourcesDir = File(tmpdir, "src/org/jetbrains/kotlin/mainKts").apply { mkdirs() }
            val helper = File(sourcesDir, "Helper.kt").apply {
                writeText("package org.jetbrains.kotlin.mainKts\n\nobject Helper { fun value() = 42 }\n")
            }
            val usesHelper = File(sourcesDir, "UsesHelper.kt").apply {
                writeText("package org.jetbrains.kotlin.mainKts\n\nclass UsesHelper { fun run() = Helper.value() }\n")
            }
            val [_, err, ret] = captureOutErrRet {
                CLICompiler.doMainNoExit(
                    K2JVMCompiler(),
                    arrayOf(
                        "-P", "plugin:kotlin.scripting:disable-script-definitions-autoloading=true",
                        K2JVMCompilerArguments::classpath.cliArgument, getMainKtsClassPath().joinToString(File.pathSeparator),
                        K2JVMCompilerArguments::destination.cliArgument, File(tmpdir, "out").path,
                        K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                        script.path,
                        helper.path,
                        usesHelper.path,
                    )
                )
            }
            assertEquals(ExitCode.OK.code, ret.code, "Expecting successful compilation, got:\n$err")
        }
    }

    @Test
    fun testCustomExtensionScriptFromSourceRootDirectory() {
        checkCustomExtensionScriptFromSourceRootDirectory()
    }

    @Test
    fun testCustomExtensionScriptFromSourceRootDirectoryWithKmpParser() {
        checkCustomExtensionScriptFromSourceRootDirectory(USE_KMP_PARSER)
    }

    private fun checkCustomExtensionScriptFromSourceRootDirectory(vararg parserArguments: String) {
        withTempDir { tmpdir ->
            // The script's extension does not end in "kts", so the tree-based (light tree or KMP parser) source collection accepts
            // it from a source directory only by the extensions that the scripting plugin registers in
            // KotlinSourceFileExtensionsProvider (see ScriptingK2CompilerPluginRegistrar); without them, the file is skipped
            val srcDir = File(tmpdir, "src").apply { mkdirs() }
            File(srcDir, "simple.customext").writeText("val greeting = \"Hello, \$name!\"\n")
            File(srcDir, "regular.kt").writeText("class Regular\n")

            val outDir = File(tmpdir, "out")
            val [_, err, ret] = captureOutErrRet {
                CLICompiler.doMainNoExit(
                    K2JVMCompiler(),
                    arrayOf(
                        *parserArguments,
                        "-P", "plugin:kotlin.scripting:disable-script-definitions-autoloading=true",
                        "-P", "plugin:kotlin.scripting:script-templates=${TestScriptWithNonKtsExtension::class.java.name}",
                        K2JVMCompilerArguments::classpath.cliArgument,
                        ForTestCompileRuntime.scriptingTestsRuntimeClasspathForTests().path,
                        K2JVMCompilerArguments::destination.cliArgument, outDir.path,
                        K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                        srcDir.path,
                    )
                )
            }
            assertEquals(ExitCode.OK.code, ret.code, "Expecting successful compilation, got:\n$err")
            assertTrue(
                File(outDir, "Simple.class").exists(),
                "Expecting the custom extension script to be collected from the source directory and compiled, got:\n$err"
            )
        }
    }

    @Test
    fun testScriptMainKtsDiscovery() {
        withTempDir { tmpdir ->

            fun compileSuccessfullyGetStdErr(fileArg: String): List<String> {
                val [_, err, ret] = captureOutErrRet {
                    CLICompiler.doMainNoExit(
                        K2JVMCompiler(),
                        arrayOf(
                            "-P",
                            "plugin:kotlin.scripting:disable-script-definitions-autoloading=true",
                            K2JVMCompilerArguments::classpath.cliArgument,
                            getMainKtsClassPath().joinToString(File.pathSeparator),
                            K2JVMCompilerArguments::destination.cliArgument,
                            tmpdir.path,
                            K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                            K2JVMCompilerArguments::verbose.cliArgument,
                            fileArg
                        )
                    )
                }
                assertEquals(ExitCode.OK.code, ret.code)
                return err.linesSplitTrim()
            }

            val loadMainKtsMessage = "logging: configure scripting: loading script definition class org.jetbrains.kotlin.mainKts.MainKtsScript using classpath"

            val res1 = compileSuccessfullyGetStdErr("$TEST_DATA_DIR/compiler/mixedCompilation/nonScript.kt")
            assertTrue(res1.none { it.startsWith(loadMainKtsMessage) })

            val res2 = compileSuccessfullyGetStdErr(SIMPLE_TEST_SCRIPT)
            assertTrue(res2.any { it.startsWith(loadMainKtsMessage) })
        }
    }

    @Test
    fun testWithAllOpenViaLegacyPluginOptions() {
        // fails on K1, see KT-74390
        if (System.getProperty(SCRIPT_TEST_BASE_COMPILER_ARGUMENTS_PROPERTY)?.contains("-language-version 1.9") == true) return

        val quoteForWin = if (SystemInfo.isWindows) "\"" else ""
        runWithKotlinc(
            arrayOf(
                "-Xplugin=" + ForTestCompileRuntime.allOpenCompilerPluginForTests().path,
                "-P", "${quoteForWin}plugin:org.jetbrains.kotlin.allopen:annotation=AllOpen$quoteForWin",
                "-script", "$TEST_DATA_DIR/integration/withAllOpenPlugin.kts",
            ), listOf("OK")
        )
    }

    @Test
    fun testWithAllOpen() {
        // this plugin syntax is not supported in K1
        if (System.getProperty(SCRIPT_TEST_BASE_COMPILER_ARGUMENTS_PROPERTY)?.contains("-language-version 1.9") == true) return

        val quoteForWin = if (SystemInfo.isWindows) "\"" else ""
        runWithKotlinc(
            arrayOf(
                "-Xcompiler-plugin=${quoteForWin}${ForTestCompileRuntime.allOpenCompilerPluginForTests().path}=annotation=AllOpen$quoteForWin",
                "-script", "$TEST_DATA_DIR/integration/withAllOpenPlugin.kts",
            ), listOf("OK")
        )
    }

    @Test
    fun testScriptErrorsWithKmpParser() {
        withTempDir { tempDir ->
            // The locations check that the diagnostics are positioned by the KMP parse tree and mapped to the script file
            val typeMismatch = File(tempDir, "typeMismatch.kts").apply { writeText("val x = 1\nval y: String = x\n") }
            runWithK2JVMCompiler(
                typeMismatch.path,
                expectedExitCode = 1,
                expectedSomeErrPatterns = listOf(".*typeMismatch\\.kts:2:17: error: initializer type mismatch.*"),
                additionalArgs = listOf(USE_KMP_PARSER),
            )
            val syntaxError = File(tempDir, "syntaxError.kts").apply { writeText("val x = 1\nfun a() {\n") }
            runWithK2JVMCompiler(
                syntaxError.path,
                expectedExitCode = 1,
                expectedSomeErrPatterns = listOf(".*syntaxError\\.kts:2:10: error: syntax error: Expecting '}'.*"),
                additionalArgs = listOf(USE_KMP_PARSER),
            )
        }
    }

    @Test
    fun testScriptAsMainKtsWithKmpParser() {
        // The file annotation is resolved during the refinement, which converts the script to FIR in a separate session.
        // The file has no extension to check that it's parsed as a script anyway.
        val scriptFile = Files.createTempFile("someScript", "").toFile()
        val additionalArgs = listOf(USE_KMP_PARSER, K2JVMCompilerArguments::defaultScriptExtension.cliArgument(".main.kts"))
        scriptFile.writeText("@file:CompilerOptions(\"-abracadabra\")\n42")
        runWithK2JVMCompiler(
            scriptFile.path,
            expectedExitCode = 1,
            expectedSomeErrPatterns = listOf("error: invalid argument: '-abracadabra'."),
            classpath = getMainKtsClassPath(),
            additionalArgs = additionalArgs,
        )
        scriptFile.writeText("@file:CompilerOptions(\"-Xrender-internal-diagnostic-names\")\n42")
        runWithK2JVMCompiler(scriptFile.path, listOf("42"), classpath = getMainKtsClassPath(), additionalArgs = additionalArgs)
    }

    @Test
    fun testAccessRegularSourceFromScriptWithKmpParser() {
        withTempDir { tmpdir ->
            val scriptPath = "$TEST_DATA_DIR/compiler/mixedCompilation/scriptAccessingNonScript.main.kts"
            val [_, err, ret] = captureOutErrRet {
                CLICompiler.doMainNoExit(
                    K2JVMCompiler(),
                    arrayOf(
                        USE_KMP_PARSER,
                        "-P", "plugin:kotlin.scripting:disable-script-definitions-autoloading=true",
                        K2JVMCompilerArguments::classpath.cliArgument, (getMainKtsClassPath() + runtimeJarForTests()).joinToString(File.pathSeparator),
                        K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
                        K2JVMCompilerArguments::allowAnyScriptsInSourceRoots.cliArgument,
                        K2JVMCompilerArguments::noStdlib.cliArgument,
                        "$TEST_DATA_DIR/compiler/mixedCompilation/nonScript.kt",
                        scriptPath,
                    )
                )
            }
            assertEquals(ExitCode.OK.code, ret.code, "Expecting successful compilation, got:\n$err")
            val [out, _, _] = captureOutErrRet {
                val cl = URLClassLoader((getMainKtsClassPath() + tmpdir).map { it.toURI().toURL() }.toTypedArray())
                val klass = cl.loadClass("ScriptAccessingNonScript_main")
                val ctor = klass.constructors.single()
                ctor.newInstance(arrayOf<String>(), File(scriptPath))
            }
            assertEquals("OK", out.trim())
        }
    }

    private fun getMainKtsClassPath(): List<File> {
        return listOf(
            ForTestCompileRuntime.mainKtsJar()
        )
    }
}

private const val SCRIPT_TEST_BASE_COMPILER_ARGUMENTS_PROPERTY = "kotlin.script.test.base.compiler.arguments"

private val USE_KMP_PARSER: String = CommonCompilerArguments::useKmpParser.cliArgument

private fun String.linesSplitTrim(): List<String> = lines().map(String::trim).filter(String::isNotEmpty)

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.jvm.compiler

import com.intellij.util.io.ZipUtil
import org.jetbrains.kotlin.cli.AbstractCliTest
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JSCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.js.K2JSCompiler
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler
import org.jetbrains.kotlin.test.JavaCompilationResult
import org.jetbrains.kotlin.test.TestCaseWithTmpdir
import org.jetbrains.kotlin.test.TestDataAssertions
import org.jetbrains.kotlin.test.compileJavaFiles
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.jetbrains.kotlin.test.testFramework.KtUsefulTestCase.getTestName
import org.jetbrains.kotlin.utils.FileUtilKt
import org.jetbrains.kotlin.utils.PathUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.assertNull
import java.io.File
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.regex.Pattern

abstract class AbstractKotlinCompilerIntegrationTest : TestCaseWithTmpdir() {
    protected abstract val testDataPath: String

    protected val testDataDirectory: File
        get() = File(testDataPath, getTestName(testInfo))

    /**
     * Compiles all sources (.java and .kt) under the directory named [libraryName] to [destination].
     * [destination] should be either a path to the directory under [tmpdir], or a path to the resulting .jar file (also under [tmpdir]).
     * Kotlin sources are compiled first, and there should be no errors or warnings. Java sources are compiled next.
     *
     * @return [destination]
     */
    protected fun compileLibrary(
        libraryName: String,
        destination: File = File(tmpdir, "$libraryName.jar"),
        additionalOptions: List<String> = emptyList(),
        compileJava: (sourceDir: File, javaFiles: List<File>, outputDir: File) -> JavaCompilationResult = { _, javaFiles, outputDir ->
            compileJavaFiles(javaFiles, listOf("-d", outputDir.path))
        },
        checkKotlinOutput: (String) -> Unit = { actual -> assertEquals(normalizeOutput("" to ExitCode.OK), actual) },
        manifest: Manifest? = null,
        extraClassPath: List<File> = emptyList(),
        cleanupAfterCompilation: Boolean = false,
    ): File {
        val sourceDir = File(testDataDirectory, libraryName)
        val javaFiles = FileUtilKt.findFilesByMask(JAVA_FILES, sourceDir)
        val kotlinFiles = FileUtilKt.findFilesByMask(KOTLIN_FILES, sourceDir)
        assert(javaFiles.isNotEmpty() || kotlinFiles.isNotEmpty()) { "There should be either .kt or .java files in the directory" }
        val isJar = destination.name.endsWith(".jar")
        val outputDir = if (isJar) File(tmpdir, "output-$libraryName") else destination

        try {
            if (kotlinFiles.isNotEmpty()) {
                val output =
                    compileKotlin(libraryName, outputDir, extraClassPath, K2JVMCompiler(), additionalOptions, expectedFileName = null)
                checkKotlinOutput(normalizeOutput(output))
            }

            if (javaFiles.isNotEmpty()) {
                outputDir.mkdirs()
                compileJava(sourceDir, javaFiles, outputDir).assertSuccessful()
            }

            if (isJar) {
                destination.delete()
                val stream =
                    if (manifest != null) JarOutputStream(destination.outputStream(), manifest)
                    else JarOutputStream(destination.outputStream())
                stream.use { jar ->
                    ZipUtil.addDirToZipRecursively(jar, destination, outputDir, "", null, null)
                }
            } else {
                assertNull(manifest) { "Manifest is ignored if destination is not a .jar file" }
            }
        } finally {
            if (cleanupAfterCompilation) {
                if (isJar) {
                    sourceDir.deleteRecursively()
                    outputDir.deleteRecursively()
                } else {
                    kotlinFiles.forEach { it.delete() }
                    javaFiles.forEach { it.delete() }
                }
            }
        }

        return destination
    }

    /**
     * Compiles all .kt sources under the directory named [libraryName] to a file named "[libraryName].js" in [tmpdir]
     *
     * @return the path to the corresponding .meta.js file, i.e. "[libraryName].meta.js"
     */
    protected fun compileJsLibrary(
        libraryName: String,
        additionalOptions: List<String> = emptyList(),
        checkKotlinOutput: (String) -> Unit = { actual -> assertEquals(normalizeOutput("" to ExitCode.OK), actual) }
    ): File {
        val destination = File(tmpdir, libraryName)
        val output = compileKotlin(
            libraryName, destination, compiler = K2JSCompiler(), additionalOptions = additionalOptions, expectedFileName = null
        )
        checkKotlinOutput(normalizeOutput(output))
        return destination
    }

    /**
     * Compiles all .kt sources under the directory named [libraryName] to a directory named "[libraryName]" in [tmpdir]
     *
     * @return the path to the corresponding directory
     */
    protected fun compileCommonLibrary(
        libraryName: String,
        additionalOptions: List<String> = emptyList(),
        checkKotlinOutput: (String) -> Unit = { actual -> assertEquals(normalizeOutput("" to ExitCode.OK), actual) }
    ): File {
        val destination = File(tmpdir, libraryName)
        val output = compileKotlin(
            libraryName,
            destination,
            compiler = KotlinMetadataCompiler(),
            additionalOptions = additionalOptions + "-Xtarget-platform=JVM,JS,WasmJs,WasmWasi,Native",
            expectedFileName = null,
            classpath = listOf(StandardLibrariesPathProviderForKotlinProject.commonStdlibForTests()),
        )
        checkKotlinOutput(normalizeOutput(output))
        return destination
    }

    protected fun normalizeOutput(output: Pair<String, ExitCode>): String {
        return AbstractCliTest.getNormalizedCompilerOutput(
            output.first,
            output.second,
            testDataDirectory.path,
            tmpdir.absolutePath
        ).removeFirWarning()
            .replace(FileUtilKt.toSystemIndependentName(tmpdir.absolutePath), "\$TMP_DIR\$")
    }

    private fun String.removeFirWarning(): String {
        return this.replace(
            "warning: language version 2.0 is experimental, there are no backwards compatibility guarantees for new language and library features\n",
            ""
        )
    }

    protected open fun compileKotlin(
        fileName: String,
        output: File,
        classpath: List<File> = emptyList(),
        compiler: CLICompiler<*> = K2JVMCompiler(),
        additionalOptions: List<String> = emptyList(),
        expectedFileName: String? = "output.txt",
        additionalSources: List<String> = emptyList(),
        stackSize: Long? = null,
        sanitizeCompilerOutput: (String) -> String = { it },
    ): Pair<String, ExitCode> {
        val args = mutableListOf<String>()
        val sourceFile = File(testDataDirectory, fileName)
        assert(sourceFile.exists()) { "Source file does not exist: ${sourceFile.absolutePath}" }
        args.add(sourceFile.path)

        additionalSources.mapTo(args) { File(testDataDirectory, it).path }

        if (compiler is K2JSCompiler) {
            args.add(K2JSCompilerArguments::libraries.cliArgument)
            args.add((classpath + PathUtil.kotlinPathsForCompiler.jsStdLibKlibPath).joinToString(File.pathSeparator))
            args.add(K2JSCompilerArguments::nopack.cliArgument)
            args.add(K2JSCompilerArguments::outputDir.cliArgument)
            args.add(output.path)
            args.add(K2JSCompilerArguments::moduleName.cliArgument)
            args.add(fileName)
        } else if (compiler is K2JVMCompiler || compiler is KotlinMetadataCompiler) {
            if (classpath.isNotEmpty()) {
                args.add(K2JVMCompilerArguments::classpath.cliArgument)
                args.add(classpath.joinToString(File.pathSeparator))
            }
            args.add(K2JVMCompilerArguments::destination.cliArgument)
            args.add(output.path)
        } else {
            throw UnsupportedOperationException(compiler.toString())
        }

        args.addAll(additionalOptions)

        val result = executeCompiler(compiler, args, stackSize)
        if (expectedFileName != null) {
            TestDataAssertions.assertEqualsToFile(File(testDataDirectory, expectedFileName), sanitizeCompilerOutput(normalizeOutput(result)))
        }
        return result
    }

    /**
     * Runs the compiler on a thread with an explicit [stackSize] when one is given, so that a test can pin how much
     * stack the whole pipeline gets instead of depending on the JVM default, which differs per platform (1 MB on
     * x86_64, 2 MB on aarch64). Any [Throwable] from that thread is rethrown on the caller's thread.
     */
    private fun executeCompiler(
        compiler: CLICompiler<*>,
        args: List<String>,
        stackSize: Long?,
    ): Pair<String, ExitCode> {
        if (stackSize == null) return AbstractCliTest.executeCompilerGrabOutput(compiler, args)

        var result: Pair<String, ExitCode>? = null
        var thrown: Throwable? = null
        val thread = Thread(null, {
            try {
                result = AbstractCliTest.executeCompilerGrabOutput(compiler, args)
            } catch (t: Throwable) {
                thrown = t
            }
        }, "compiler-with-$stackSize-bytes-of-stack", stackSize)
        thread.start()
        thread.join()
        thrown?.let { throw it }
        return result ?: error("The compiler thread produced neither a result nor a failure")
    }

    companion object {
        private val KOTLIN_FILES = Pattern.compile(".*\\.kt$")

        @JvmStatic
        protected val JAVA_FILES = Pattern.compile(".*\\.java$")!!
    }
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental

import org.jetbrains.kotlin.TestWithWorkingDir
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compilerRunner.OutputItemsCollectorImpl
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.components.ICFileMappingTracker
import org.jetbrains.kotlin.incremental.components.LookupInfo
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.incremental.testingUtils.*
import org.jetbrains.kotlin.incremental.utils.TestLookupTracker
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.test.TestDataAssertions
import org.jetbrains.kotlin.test.testFramework.KtUsefulTestCase.assertSameLinesWithFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import java.io.File

abstract class AbstractJvmLookupTrackerTest : AbstractLookupTrackerTest() {

    private val sourceToOutputMapping = hashMapOf<File, MutableSet<File>>()

    @BeforeEach
    override fun setUp() {
        super.setUp()
        sourceToOutputMapping.clear()
    }

    override fun markDirty(removedAndModifiedSources: Iterable<File>) {
        for (sourceFile in removedAndModifiedSources) {
            val outputs = sourceToOutputMapping.remove(sourceFile) ?: continue
            for (output in outputs) {
                output.delete()
            }
        }
    }

    override fun processCompilationResults(outputItemsCollector: OutputItemsCollectorImpl) {
        for ((sourceFiles, outputFile) in outputItemsCollector.outputs) {
            if (outputFile.extension == "kotlin_module") continue

            for (sourceFile in sourceFiles) {
                val outputsForSource = sourceToOutputMapping.getOrPut(sourceFile) { hashSetOf() }
                outputsForSource.add(outputFile)
            }
        }
    }

    override fun runCompiler(filesToCompile: Iterable<File>, messageCollector: MessageCollector, services: Services): ExitCode {
        val javaSources = srcDir.walk().filter { it.isFile && it.extension == "java" }

        val args = K2JVMCompilerArguments().apply {
            disableDefaultScriptingPlugin = true
            moduleName = "test"
            freeArgs = (filesToCompile + javaSources).map { it.absolutePath }
            destination = outDir.absolutePath
            // Classes compiled at the previous steps and the standard library.
            // The library is passed explicitly: this module's tests run without the compiler distribution
            classpathAsList = listOf(outDir, ForTestCompileRuntime.runtimeJarForTests()).filter { it.exists() }
            noStdlib = true
        }

        return withIncrementalCompilation(args) {
            K2JVMCompiler().exec(messageCollector, services, args)
        }
    }
}

abstract class AbstractLookupTrackerTest : TestWithWorkingDir() {
    private val DECLARATION_KEYWORDS = listOf("interface", "class", "enum class", "object", "fun", "operator fun", "val", "var")
    private val DECLARATION_STARTS_WITH = DECLARATION_KEYWORDS.map { it + " " }

    // ignore KDoc like comments which starts with `/**`, example: /** text */
    private val COMMENT_WITH_LOOKUP_INFO = "/\\*[^*]+\\*/".toRegex()

    protected lateinit var srcDir: File
    protected lateinit var outDir: File
    protected var optionalVariantSuffix: OptionalVariantSuffix = OptionalVariantSuffix.K2
    protected open var filterBuiltins = false
    protected open var distinguishPackageAndClassLookups = true

    @BeforeEach
    override fun setUp() {
        super.setUp()
        srcDir = File(workingDir, "src").apply { mkdirs() }
        outDir = File(workingDir, "out")
    }

    protected abstract fun markDirty(removedAndModifiedSources: Iterable<File>)
    protected abstract fun processCompilationResults(outputItemsCollector: OutputItemsCollectorImpl)
    protected abstract fun runCompiler(filesToCompile: Iterable<File>, messageCollector: MessageCollector, services: Services): ExitCode

    protected open val buildLogFinder: BuildLogFinder
        get() = BuildLogFinder(isGradleEnabled = false)

    fun runTest(path: String) {
        val sb = StringBuilder()
        fun StringBuilder.indentln(string: String) {
            appendLine("  $string")
        }

        fun CompilerOutput.logOutput(stepName: String) {
            sb.appendLine("==== $stepName ====")

            sb.appendLine("Compiling files:")
            for (compiledFile in compiledFiles.sortedBy { it.canonicalPath }) {
                val lookupsFromFile = lookups[compiledFile]
                val lookupStatus = when {
                    lookupsFromFile == null -> "(unknown)"
                    lookupsFromFile.isEmpty() -> "(no lookups)"
                    else -> ""
                }
                val relativePath = compiledFile.toRelativeString(workingDir).replace("\\", "/")
                sb.indentln("$relativePath$lookupStatus")
            }

            sb.appendLine("Exit code: $exitCode")
            errors.forEach(sb::indentln)

            sb.appendLine()
        }

        val testDir = ForTestCompileRuntime.transformTestDataPath(path)
        val workToOriginalFileMap = HashMap(copyTestSources(testDir, srcDir, filePrefix = "", optionalVariantSuffix = optionalVariantSuffix))
        var dirtyFiles = srcDir.walk().filterTo(HashSet()) { it.isKotlinFile(setOf("kt", "kts")) }
        val steps = getModificationsToPerform(
            testDir,
            moduleNames = null,
            allowNoFilesWithSuffixInTestData = true,
            touchPolicy = TouchPolicy.CHECKSUM,
            optionalVariantSuffix = optionalVariantSuffix
        )
            .filter { it.isNotEmpty() }

        val filesToLookups = arrayListOf<Map<File, List<LookupInfo>>>()
        fun CompilerOutput.originalFilesToLookups() =
            compiledFiles.associateBy({ workToOriginalFileMap[it]!! }, { lookups[it] ?: emptyList() })

        make(dirtyFiles).apply {
            logOutput("INITIAL BUILD")
            filesToLookups.add(originalFilesToLookups())

        }
        for ([i, modifications] in steps.withIndex()) {
            dirtyFiles = modifications.mapNotNullTo(HashSet()) { it.perform(workingDir, workToOriginalFileMap) }
            make(dirtyFiles).apply {
                logOutput("STEP ${i + 1}")
                filesToLookups.add(originalFilesToLookups())
            }
        }

        buildLogFinder.findBuildLog(testDir)?.let { expectedBuildLog ->
            assertSameLinesWithFile(expectedBuildLog.canonicalPath, sb.toString())
        }

        assertEquals(steps.size + 1, filesToLookups.size)
        for ([i, lookupsAtStepI] in filesToLookups.withIndex()) {
            val step = if (i == 0) "INITIAL BUILD" else "STEP $i"
            for ([file, lookups] in lookupsAtStepI) {
                checkLookupsInFile(step, file, lookups)
            }
        }
    }

    private class CompilerOutput(
        val exitCode: String,
        val errors: List<String>,
        val compiledFiles: Iterable<File>,
        val lookups: Map<File, List<LookupInfo>>,
    )

    private fun make(filesToCompile: Iterable<File>): CompilerOutput {
        filesToCompile.forEach {
            it.writeText(it.readText().replace(COMMENT_WITH_LOOKUP_INFO, ""))
        }

        markDirty(filesToCompile)
        val lookupTracker = TestLookupTracker()
        val messageCollector = MessageCollectorImpl()
        val outputItemsCollector = OutputItemsCollectorImpl()
        val services = Services.Builder().run {
            register(LookupTracker::class.java, lookupTracker)
            register(ICFileMappingTracker::class.java, ICFileMappingTrackerImpl(outputItemsCollector))
            registerAdditionalServices()
            build()
        }
        val exitCode = runCompiler(filesToCompile, messageCollector, services)
        if (exitCode == ExitCode.OK) {
            processCompilationResults(outputItemsCollector)
        }

        val lookups = lookupTracker.lookups.groupBy { File(it.filePath) }
        val lookupsFromCompiledFiles = filesToCompile.associateWith { (lookups[it] ?: emptyList()) }
        return CompilerOutput(exitCode.toString(), messageCollector.errors.map { it.message }, filesToCompile, lookupsFromCompiledFiles)
    }

    protected open fun Services.Builder.registerAdditionalServices() {}

    private fun checkLookupsInFile(step: String, expectedFile: File, lookupsFromFile: List<LookupInfo>) {
        val text = expectedFile.readText().replace(COMMENT_WITH_LOOKUP_INFO, "")
        val lines = text.lines().toMutableList()

        val lookupsWithoutPosition = lookupsFromFile.filter { it.position.line <= 0 }
        assert(lookupsWithoutPosition.isEmpty()) {
            "Lookups without position after $step in ${expectedFile.name}:\n" +
                    lookupsWithoutPosition.joinToString("\n") { "  lookup without position: ${it.scopeFqName.ifEmpty { "<root>" }}/${it.name}" }
        }

        for ([line, lookupsFromLine] in lookupsFromFile.groupBy { it.position.line }) {
            val columnToLookups = lookupsFromLine.groupBy { it.position.column }.toList().sortedBy { it.first }

            val lineContent = lines[line - 1]
            val parts = ArrayList<CharSequence>(columnToLookups.size * 2)

            var start = 0

            for ([column, lookupsFromColumn] in columnToLookups) {
                val end = column - 1
                parts.add(lineContent.subSequence(start, end))

                lookupsFromColumn.mapNotNullTo(sortedSetOf()) { lookupInfo ->
                    if (filterBuiltins &&
                        ClassId(FqName(lookupInfo.scopeFqName), Name.identifier(lookupInfo.name)) in StandardClassIds.allBuiltinTypes
                    ) {
                        null
                    } else {
                        val rest = lineContent.substring(end)

                        val name =
                            when {
                                rest.startsWith(lookupInfo.name) || // same name
                                        rest.startsWith("$" + lookupInfo.name) || // backing field
                                        DECLARATION_STARTS_WITH.any { rest.startsWith(it) } // it's declaration
                                -> ""
                                else -> "(" + lookupInfo.name + ")"
                            }

                        val prefix =
                            if (distinguishPackageAndClassLookups) lookupInfo.scopeKind.toString()[0].lowercaseChar().toString()
                            else "p"
                        prefix + ":" + lookupInfo.scopeFqName.let { it.ifEmpty { "<root>" } } + name
                    }
                }.takeIf { it.isNotEmpty() }
                    ?.joinToString(separator = " ", prefix = "/*", postfix = "*/")
                    ?.also {
                        parts.add(it)
                    }

                start = end
            }

            lines[line - 1] = parts.joinToString("") + lineContent.subSequence(start, lineContent.length)
        }

        val actual = lines.joinToString("\n")
        TestDataAssertions.assertEqualsToFile("Lookups do not match after $step", expectedFile, actual)
    }
}

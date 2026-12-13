/*
 * Copyright 2010-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir

import com.intellij.openapi.util.Disposer
import com.sun.management.HotSpotDiagnosticMXBean
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.ObsoleteTestInfrastructure
import org.jetbrains.kotlin.cli.DEFAULT_PARSE_TREE_KIND
import org.jetbrains.kotlin.cli.common.collectSources
import org.jetbrains.kotlin.cli.common.toBooleanLenient
import org.jetbrains.kotlin.cli.jvm.compiler.*
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.diagnostics.impl.PendingDiagnosticsReporterImpl
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.collectors.AbstractDiagnosticCollector
import org.jetbrains.kotlin.fir.analysis.collectors.components.DiagnosticComponentsFactory
import org.jetbrains.kotlin.fir.builder.MultiplatformParsing2Fir
import org.jetbrains.kotlin.fir.builder.PsiRawFirBuilder
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.lightTree.LightTree2Fir
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.impl.FirProviderImpl
import org.jetbrains.kotlin.fir.resolve.transformers.FirTransformerBasedResolveProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.createAllCompilerResolveProcessors
import org.jetbrains.kotlin.fir.scopes.ProcessorAction
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.utils.addToStdlib.reverse
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled
import java.io.File
import java.io.FileOutputStream
import java.io.PrintStream
import java.lang.management.ManagementFactory

private const val FAIL_FAST = true

const val FIR_LOGS_PATH = "tmp/fir-logs"
private const val FIR_MEMORY_DUMPS_PATH = "tmp/memory-dumps"

internal val PASSES = System.getProperty("fir.bench.passes")?.toInt() ?: 3
internal val SEPARATE_PASS_DUMP = System.getProperty("fir.bench.dump.separate_pass", "false").toBooleanLenient()!!
private val APPEND_ERROR_REPORTS = System.getProperty("fir.bench.report.errors.append", "false").toBooleanLenient()!!
private val RUN_CHECKERS = System.getProperty("fir.bench.run.checkers", "false").toBooleanLenient()!!

internal const val PARSER_PROPERTY = "fir.bench.parser"

/**
 * The parser that builds raw FIR. It's selected by the [PARSER_PROPERTY] property (`psi`, `light-tree` or `kmp`)
 * and defaults to the parser of [DEFAULT_PARSE_TREE_KIND].
 *
 * It's lazy to report an unsupported value on every access instead of failing the initialization of the file class,
 * which hides the message behind `NoClassDefFoundError`.
 */
internal val PARSE_TREE_KIND: ParseTreeKind by lazy {
    val parseTreeKeyToKindMap = mapOf(
        "psi" to PsiParseTreeKind,
        "light-tree" to LightTreeParseTreeKind,
        "kmp" to KmpParseTreeKind,
    )
    val supportedValues = parseTreeKeyToKindMap.keys.joinToString(", ")

    // The property is replaced, and ignoring it silently would benchmark another parser than the one requested
    check(System.getProperty("fir.bench.use.light.tree") == null) {
        "`fir.bench.use.light.tree` is not supported anymore, use `$PARSER_PROPERTY` ($supportedValues) instead"
    }

    val defaultParseTreeKey = parseTreeKeyToKindMap.reverse().getValue(DEFAULT_PARSE_TREE_KIND)
    val parserValue = System.getProperty(PARSER_PROPERTY, defaultParseTreeKey)

    parseTreeKeyToKindMap[parserValue]
        ?: error("Unknown value of '$PARSER_PROPERTY': '$parserValue'. The supported values are $supportedValues")
}

/** Makes it visible in the log which parser is benchmarked, e.g., when the property is mistyped and the default is used. */
internal fun printSelectedParser() {
    val parserOrigin = if (System.getProperty(PARSER_PROPERTY) != null) "set by `$PARSER_PROPERTY`" else "default"
    println("Parser: ${PARSE_TREE_KIND::class.simpleName} ($parserOrigin)")
}

private val DUMP_MEMORY = System.getProperty("fir.bench.dump.memory", "false").toBooleanLenient()!!

class FirResolveModularizedTotalKotlinTestPure(config: ModularizedTestConfig) : AbstractFrontendModularizedTest(config) {

    private lateinit var bench: FirResolveBench
    private var bestStatistics: FirResolveBench.TotalStatistics? = null
    private var bestPass: Int = 0

    private val asyncProfilerControl = AsyncProfilerControl()

    @OptIn(ObsoleteTestInfrastructure::class)
    private fun runAnalysis(moduleData: ModuleData, environment: KotlinCoreEnvironment, configuration: CompilerConfiguration) {

        val projectEnvironment = environment.toVfsBasedProjectEnvironment()

        val sourceFiles: Collection<KtSourceFile> = when (configuration.parseTreeKind) {
            PsiParseTreeKind -> {
                projectEnvironment.computeKtSources(configuration).map { KtPsiSourceFile(it) }
            }
            LightTreeParseTreeKind, KmpParseTreeKind -> {
                collectSources(configuration, projectEnvironment).platformSources
            }
            else -> shouldNotBeCalled("Unsupported parse tree kind")
        }

        val session =
            FirTestSessionFactoryHelper.createSessionForTests(
                projectEnvironment,
                configuration,
                JvmClasspath.ProjectLibraries(),
                moduleData.qualifiedName,
                moduleData.friendDirs.map { it.toPath() },
                configuration.languageVersionSettings
            )

        val scopeSession = ScopeSession()
        val processors = createAllCompilerResolveProcessors(session, scopeSession).let {
            if (RUN_CHECKERS) {
                it + FirCheckersResolveProcessor(session, scopeSession, MppCheckerKind.Common)
            } else {
                it
            }
        }

        val firProvider = session.firProvider as FirProviderImpl

        val firFiles = when (configuration.parseTreeKind) {
            PsiParseTreeKind -> {
                val builder = PsiRawFirBuilder(session, firProvider.kotlinScopeProvider)
                bench.buildFiles(builder, sourceFiles.map { it as KtPsiSourceFile })
            }
            LightTreeParseTreeKind -> {
                val lightTree2Fir = LightTree2Fir(session, firProvider.kotlinScopeProvider, diagnosticsReporter = null)
                bench.buildFiles(lightTree2Fir, sourceFiles)
            }
            KmpParseTreeKind -> {
                val kmpTree2Fir = MultiplatformParsing2Fir(session, firProvider.kotlinScopeProvider, diagnosticsReporter = null)
                bench.buildFiles(kmpTree2Fir, sourceFiles)
            }
            else -> shouldNotBeCalled("Unsupported parse tree kind")
        }


        bench.processFiles(firFiles, processors)

        createMemoryDump(moduleData)
    }

    private val dumpedModules = mutableSetOf<String>()

    override fun processModule(moduleData: ModuleData): ProcessorAction {
        val disposable = Disposer.newDisposable("Disposable for ${FirResolveModularizedTotalKotlinTestPure::class.simpleName}.processModule")

        val configuration = createDefaultConfiguration(moduleData)
        configureLanguageVersionSettings(configuration, moduleData, LanguageVersion.fromVersionString(LANGUAGE_VERSION_K2)!!)
        configuration.parseTreeKind = PARSE_TREE_KIND

        @OptIn(CoreEnvironmentDeprecation::class)
        val environment = KotlinCoreEnvironment.create(disposable, configuration)
        try {
            runAnalysis(moduleData, environment, configuration)
        } finally {
            environment.projectEnvironment.environment.application.runWriteAction {
                Disposer.dispose(disposable)
            }
        }

        if (bench.hasFiles && FAIL_FAST) return ProcessorAction.STOP
        return ProcessorAction.NEXT
    }

    override fun beforePass(pass: Int) {
        System.gc()
        asyncProfilerControl.beforePass(pass, reportDateStr)
    }

    override fun afterPass(pass: Int) {

        asyncProfilerControl.afterPass(pass, reportDateStr)

        val statistics = bench.getTotalStatistics()
        statistics.report(System.out, "Pass $pass")

        saveReport(pass, statistics)
        if (statistics.totalTime < (bestStatistics?.totalTime ?: Long.MAX_VALUE)) {
            bestStatistics = statistics
            bestPass = pass
        }
        if (!SEPARATE_PASS_DUMP) {
            dumpedModules.clear()
        }
        if (FAIL_FAST) {
            bench.throwFailure()
        }
    }

    override fun afterAllPasses() {
        val bestStatistics = bestStatistics ?: return
        printStatistics(bestStatistics, "Best pass: $bestPass")
        printErrors(bestStatistics)
    }

    private fun saveReport(pass: Int, statistics: FirResolveBench.TotalStatistics) {
        printStatistics(statistics, "PASS $pass")
    }

    private fun printErrors(statistics: FirResolveBench.TotalStatistics) {
        PrintStream(
            FileOutputStream(
                reportDir().resolve("errors-$reportDateStr.log"),
                APPEND_ERROR_REPORTS
            )
        ).use(statistics::reportErrors)
    }

    private fun printStatistics(statistics: FirResolveBench.TotalStatistics, header: String) {
        PrintStream(
            FileOutputStream(
                reportDir().resolve("report-$reportDateStr.log"),
                true
            )
        ).use { stream ->
            statistics.report(stream, header)
            stream.println()
            stream.println()
        }
    }

    private fun beforeAllPasses() {
        pinCurrentThreadToIsolatedCpu()
    }

    override fun testTotalKotlin() {

        beforeAllPasses()

        printSelectedParser()

        for (i in 0 until PASSES) {
            println("Pass $i")
            bench = FirResolveBench(withProgress = false)
            runTestOnce(i)
        }
        afterAllPasses()
    }

    private fun createMemoryDump(moduleData: ModuleData) {
        if (!DUMP_MEMORY) return
        val name = "module_${moduleData.name}.hprof"
        val dir = File(FIR_MEMORY_DUMPS_PATH).also {
            it.mkdirs()
        }
        val filePath = dir.resolve(name).absolutePath
        createMemoryDump(filePath)
    }

    private fun createMemoryDump(filePath: String) {
        val server = ManagementFactory.getPlatformMBeanServer()
        val mxBean = ManagementFactory.newPlatformMXBeanProxy(
            server, "com.sun.management:type=HotSpotDiagnostic", HotSpotDiagnosticMXBean::class.java
        )
        mxBean.dumpHeap(filePath, true)
    }
}

class FirCheckersResolveProcessor(
    session: FirSession,
    scopeSession: ScopeSession,
    mppCheckerKind: MppCheckerKind
) : FirTransformerBasedResolveProcessor(session, scopeSession, phase = null) {
    val diagnosticCollector: AbstractDiagnosticCollector = DiagnosticComponentsFactory.create(session, scopeSession, mppCheckerKind)

    override val transformer: FirTransformer<Nothing?> = FirCheckersRunnerTransformer(diagnosticCollector)
}

class FirCheckersRunnerTransformer(
    private val diagnosticCollector: AbstractDiagnosticCollector,
) : FirTransformer<Nothing?>() {
    override fun <E : FirElement> transformElement(element: E, data: Nothing?): E {
        return element
    }

    override fun transformFile(file: FirFile, data: Nothing?): FirFile = file.also {
        withFileAnalysisExceptionWrapping(file) {
            val diagnosticsCollector = DiagnosticsCollectorImpl()
            val diagnosticsReporter = PendingDiagnosticsReporterImpl(diagnosticsCollector)
            diagnosticCollector.collectDiagnostics(file, diagnosticsReporter)
        }
    }
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline.jvm

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.DiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.diagnostics
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFirFile
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getResolutionFacade
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.GroupedKtSources
import org.jetbrains.kotlin.cli.common.allFiles
import org.jetbrains.kotlin.cli.common.messages.SyntaxErrorReporter
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.jvmClasspathRoots
import org.jetbrains.kotlin.cli.jvm.config.jvmModularRoots
import org.jetbrains.kotlin.compiler.plugin.registerInProject
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.jvmTarget
import org.jetbrains.kotlin.config.perfManager
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.moduleName
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.NonSuppressingDiagnosticContext
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.pipeline.SingleModuleFrontendOutput
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhaseRecursively
import org.jetbrains.kotlin.modules.Module
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.util.ParallelFrontendExecutor
import java.io.File

/**
 * An experimental frontend, which is not for production: instead of the compiler sessions and the resolve processors, it creates
 * the sessions of the Analysis API and resolves the declarations of the module by the lazy resolution of the low-level FIR API.
 *
 * The lazy resolution is thread-safe, so the files are resolved in the threads of `-Xparallel-frontend-threads` with no assumption
 * about the dependencies between the files. The result is passed to FIR2IR and the backend of the compiler as is.
 *
 * The Analysis API has its own project environment, which is created in addition to the one of the compiler. The latter is still used
 * by the backend.
 */
@OptIn(KaImplementationDetail::class)
internal class JvmAnalysisApiFrontend private constructor(
    private val configuration: CompilerConfiguration,
    private val mode: String,
    private val session: StandaloneAnalysisAPISession,
    private val sourceModule: KaSourceModule,
) {
    private val threads: Int = configuration.languageVersionSettings.getFlag(AnalysisFlags.parallelFrontendThreads)

    fun resolveAndCheck(diagnosticsCollector: BaseDiagnosticsCollector): SingleModuleFrontendOutput {
        val ktFiles = session.modulesWithFiles.getValue(sourceModule).filterIsInstance<KtFile>().sortedBy { it.virtualFilePath }
        val facade = sourceModule.getResolutionFacade(session.project)
        configuration.perfManager?.addSourcesStats(ktFiles.size, ktFiles.sumOf { it.text.count { char -> char == '\n' } })
        val phaseTimes = if (System.getProperty("kotlin.fir.phase.times") != null) StringBuilder("PHASES") else null

        fun measure(name: Any, action: () -> Unit) {
            val start = System.nanoTime()
            action()
            phaseTimes?.append(' ')?.append(name)?.append('=')?.append((System.nanoTime() - start) / 1_000_000)
        }

        val firFiles = arrayOfNulls<FirFile>(ktFiles.size)
        measure(FirResolvePhase.RAW_FIR) {
            forEachFileIndex(ktFiles) { index ->
                firFiles[index] = ktFiles[index].getOrBuildFirFile(facade)
            }
        }

        val phases = when (mode) {
            "direct" -> listOf(FirResolvePhase.BODY_RESOLVE)
            else -> FirResolvePhase.entries.filter { it > FirResolvePhase.RAW_FIR }
        }
        for (phase in phases) {
            measure(phase) {
                forEachFileIndex(ktFiles) { index ->
                    firFiles[index]!!.lazyResolveToPhaseRecursively(phase)
                }
            }
        }

        measure("CHECKERS") {
            collectDiagnostics(ktFiles, facade, diagnosticsCollector)
        }
        phaseTimes?.let(System.err::println)

        val firSession = facade.useSiteFirSession
        // The scope session of the calling thread: FIR2IR runs in this thread too.
        return SingleModuleFrontendOutput(firSession, firSession.getScopeSession(), firFiles.map { it!! })
    }

    private fun collectDiagnostics(ktFiles: List<KtFile>, facade: LLResolutionFacade, diagnosticsCollector: BaseDiagnosticsCollector) {
        for (ktFile in ktFiles) {
            SyntaxErrorReporter.reportSyntaxErrors(ktFile, diagnosticsCollector)
        }

        // The collector of the compilation is not thread-safe, so the diagnostics are reported afterward in the order of the files.
        val diagnosticsOfFiles = arrayOfNulls<List<KtDiagnostic>>(ktFiles.size)
        forEachFileIndex(ktFiles) { index ->
            diagnosticsOfFiles[index] = ktFiles[index].diagnostics(facade, DiagnosticCheckerFilter.ONLY_DEFAULT_CHECKERS)
                .filter { !it.isSuppressed }
                .map { it.diagnostic }
                .toList()
        }
        for ([index, ktFile] in ktFiles.withIndex()) {
            val context = NonSuppressingDiagnosticContext(KtPsiSourceFile(ktFile), configuration.languageVersionSettings, PsiParseTreeKind)
            for (diagnostic in diagnosticsOfFiles[index]!!) {
                diagnosticsCollector.report(diagnostic, context)
            }
        }
    }

    private inline fun forEachFileIndex(ktFiles: List<KtFile>, crossinline action: (Int) -> Unit) {
        ParallelFrontendExecutor.forEachParallel(ktFiles.indices.toList(), threads) { _, index -> action(index) }
    }

    companion object {
        /**
         * @return the reason why the compilation is not supported by this frontend, or `null` if it is supported
         */
        fun findUnsupportedFeature(configuration: CompilerConfiguration, sources: GroupedKtSources, modules: List<Module>): String? = when {
            modules.size > 1 -> "a chunk of several modules"
            sources.commonSources.isNotEmpty() || configuration.languageVersionSettings.supportsFeature(LanguageFeature.MultiPlatformProjects) ->
                "a multiplatform compilation"
            sources.allFiles.any { it.name.endsWith(".kts") } -> "scripts"
            configuration[JVMConfigurationKeys.INCREMENTAL_COMPILATION_COMPONENTS] != null -> "an incremental compilation"
            else -> null
        }

        fun create(
            configuration: CompilerConfiguration,
            mode: String,
            rootDisposable: Disposable,
            sources: GroupedKtSources,
            module: Module?,
        ): JvmAnalysisApiFrontend {
            val projectDisposable = Disposer.newDisposable(rootDisposable, "The project of the Analysis API frontend")
            lateinit var sourceModule: KaSourceModule
            val session = buildStandaloneAnalysisAPISession(projectDisposable) {
                buildKtModuleProvider {
                    // The platform carries the JVM target, which the checkers of the session depend on.
                    val jvmPlatform = JvmPlatforms.jvmPlatformByTargetVersion(configuration.jvmTarget ?: JvmTarget.DEFAULT)
                    platform = jvmPlatform

                    val friendRoots = buildSet {
                        configuration[JVMConfigurationKeys.FRIEND_PATHS].orEmpty().mapTo(this) { File(it).absoluteFile }
                        module?.getFriendPaths().orEmpty().mapTo(this) { File(it).absoluteFile }
                    }
                    val libraryRoots = (configuration.jvmModularRoots + configuration.jvmClasspathRoots).map { it.absoluteFile }.distinct()
                    val jdkHome = configuration[JVMConfigurationKeys.JDK_HOME]

                    // All the libraries are one module, and all the friend libraries are another one, as each library module
                    // has its own session, and a lookup of a symbol goes through the sessions of all the dependencies.
                    fun buildLibraryModule(name: String, roots: List<File>): KaLibraryModule? {
                        if (roots.isEmpty()) return null
                        return addModule(
                            buildKtLibraryModule {
                                platform = jvmPlatform
                                libraryName = name
                                addBinaryRoots(roots.map(File::toPath))
                            }
                        )
                    }

                    val [friendLibraryRoots, regularLibraryRoots] = libraryRoots.filter { it.exists() }.partition { it in friendRoots }
                    val regularLibraries = buildLibraryModule("libraries", regularLibraryRoots)
                    val friendLibraries = buildLibraryModule("friend libraries", friendLibraryRoots)
                    val jdk = jdkHome?.let {
                        addModule(
                            buildKtSdkModule {
                                platform = jvmPlatform
                                libraryName = "JDK"
                                addBinaryRootsFromJdkHome(it.toPath(), isJre = false)
                            }
                        )
                    }

                    sourceModule = addModule(
                        buildKtSourceModule {
                            platform = jvmPlatform
                            moduleName = configuration.moduleName ?: "main"
                            languageVersionSettings = configuration.languageVersionSettings
                            for (source in sources.allFiles) {
                                source.path?.let { addSourceRoot(File(it).toPath()) }
                            }
                            for (root in configuration.getList(CLIConfigurationKeys.CONTENT_ROOTS)) {
                                if (root is JavaSourceRoot) addSourceRoot(root.file.toPath())
                            }
                            regularLibraries?.let(::addRegularDependency)
                            friendLibraries?.let(::addFriendDependency)
                            jdk?.let(::addRegularDependency)
                        }
                    )
                }
            }
            configuration.extensionsStorage?.registerInProject(session.project) { "Error during registering compiler extensions: $it" }
            return JvmAnalysisApiFrontend(configuration, mode, session, sourceModule)
        }
    }
}

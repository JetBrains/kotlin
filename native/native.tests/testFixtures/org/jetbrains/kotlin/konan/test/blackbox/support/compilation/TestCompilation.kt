/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox.support.compilation

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.config.nativeBinaryOptions.BinaryOptionWithValue
import org.jetbrains.kotlin.config.nativeBinaryOptions.BinaryOptions
import org.jetbrains.kotlin.config.nativeBinaryOptions.RuntimeAssertsMode
import org.jetbrains.kotlin.io.resolvablePropertyList
import org.jetbrains.kotlin.konan.target.*
import org.jetbrains.kotlin.konan.test.blackbox.support.*
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCase.*
import org.jetbrains.kotlin.konan.test.blackbox.support.TestModule.Companion.allDependsOnDependencies
import org.jetbrains.kotlin.konan.test.blackbox.support.TestModule.Companion.directDependsOnDependencies
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.ExecutableCompilation.Companion.applyFileCheckArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.ExecutableCompilation.Companion.applyPartialLinkageArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.ExecutableCompilation.Companion.applyTestRunnerSpecificArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.ExecutableCompilation.Companion.assertTestDumpFileNotEmptyIfExists
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact.*
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationDependencyType.*
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult.Companion.assertSuccess
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.*
import org.jetbrains.kotlin.konan.test.blackbox.support.util.*
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertTrue
import org.jetbrains.kotlin.test.services.JUnit5Assertions.fail
import java.io.File

private fun AssertionsMode.assertionsEnabledWith(optimizationMode: OptimizationMode) = when (this) {
    AssertionsMode.ALWAYS_ENABLE -> true
    AssertionsMode.ALWAYS_DISABLE -> false
    else -> optimizationMode != OptimizationMode.OPT
}

abstract class TestCompilation<A : TestCompilationArtifact> {
    abstract val result: TestCompilationResult<out A>
}

abstract class BasicCompilation<A : TestCompilationArtifact>(
    protected val targets: KotlinNativeTargets,
    protected val home: KotlinNativeHome,
    private val classLoader: KotlinNativeClassLoader,
    private val optimizationMode: OptimizationMode,
    private val compilerOutputInterceptor: CompilerOutputInterceptor,
    private val threadStateChecker: ThreadStateChecker,
    private val sanitizer: Sanitizer,
    private val gcType: GCType,
    private val gcScheduler: GCScheduler,
    private val allocator: Allocator,
    private val compressedRefs: CompressedRefs,
    private val platformLibs: PlatformLibs,
    private val binaryOptions: ExplicitBinaryOptions,
    protected val freeCompilerArgs: TestCompilerArgs,
    protected val compilerPlugins: CompilerPlugins,
    protected val cacheMode: CacheMode,
    protected val dependencies: CategorizedDependencies,
    protected val expectedArtifact: A
) : TestCompilation<A>() {

    protected abstract val sourceModules: Collection<TestModule>
    protected open val tryPassSystemCacheDirectory: Boolean = true

    // Runs the compiler and memorizes the result on property access.
    final override val result: TestCompilationResult<out A> by lazy {
        val failures = dependencies.failures
        if (failures.isNotEmpty())
            TestCompilationResult.DependencyFailures(causes = failures)
        else
            doCompile()
    }

    /**
     * IR validation options passed to the compiler.
     */
    protected open val irValidationCompilerOptions = listOf(
        // Enable basic IR validation before all lowerings (IrValidationBeforeLoweringPhase)
        // and after all lowerings (IrValidationAfterLoweringsSecondStagePhase).
        "-Xverify-ir=error",
        // Additionally, validate IR after each compilation phase
        "-Xphases-to-validate-after=all"
    )

    private fun ArgsBuilder.applyCommonArgs() {
        add("-kotlin-home", home.dir.absolutePath)
        val sdk = targets.customSdk
        if (sdk == null) add("-target", targets.testTarget.name)
        else add("-Xcustom-sdk=${sdk.root}")
        optimizationMode.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        if (freeCompilerArgs.assertionsMode.assertionsEnabledWith(optimizationMode))
            add("-enable-assertions")

        add(irValidationCompilerOptions)
        add("-Xallow-kotlin-package")

        threadStateChecker.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        sanitizer.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        gcType.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        gcScheduler.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        allocator.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        platformLibs.compilerFlag?.let { compilerFlag -> add(compilerFlag) }
        compressedRefs.compilerFlag?.let { compilerFlag -> add(compilerFlag) }

        add("-Xllvm-variant=${targets.llvmVariant}")

        add(provisionedXcodeCompilerArgs)

        binaryOptions.options.let { options ->
            when {
                // Explicitly mentioned runtimeAssertionsMode overrides default test infra behaviour.
                options.singleOrNull { it.compilerConfigurationKey == BinaryOptions.runtimeAssertionsMode } != null -> options
                // Default test infra behaviour: enable runtime asserts if needed.
                freeCompilerArgs.assertionsMode.assertionsEnabledWith(optimizationMode) -> {
                    options + BinaryOptionWithValue(BinaryOptions.runtimeAssertionsMode, RuntimeAssertsMode.PANIC, "panic")
                }
                else -> options
            }
        }
            .filter {
                // smallBinary is not compatible with debug.
                val isSmallBinaryEnabled =
                    it.compilerConfigurationKey.toString() == BinaryOptions.smallBinary.toString() && (it.value as Boolean)
                !(isSmallBinaryEnabled && optimizationMode == OptimizationMode.DEBUG)
            }
            .forEach { add(it.asCompilerCliArgument()) }
    }

    protected fun ArgsBuilder.applyMinidumpArgs() {
        add("-Xbinary=minidumpLocation=${expectedArtifact.logFile.parentFile.absolutePath}")

        // SIGTERM is what happens to the process when it's killed by a timeout. Generate minidumps in this case to help debug.
        if (targets.testTarget.family == Family.OSX) {
            add("-Xbinary=minidumpOnSIGTERM=true")
        }
    }

    protected abstract fun applySpecificArgs(argsBuilder: ArgsBuilder)
    protected open fun applyDependencies(argsBuilder: ArgsBuilder) = with(argsBuilder) {
        if (this@BasicCompilation !is LibraryCompilation) {
            // To use static caches, `-Xcache-directory=` option must be provided for backend, similar to what old infra did.
            // This is so-known 2nd compilation stage, which can also be a result of a split, which happens in driver.
            // (The split: "source to binary" is splitted to "source to klib"+"klib to binary" )
            // Now three subclasses of SourceBasedCompilation use backend, and need the option,
            // but not LibraryCompilation(which uses only frontend, thus can be used only as 1st compilation stage).
            // For LibraryCompilation any backend-related options are useless.
            // All this would "soon" change, when 1-stage testing would be stopped, and SourceBasedCompilation would have only one subclass:
            // LibraryCompilation. Three others (Executable, ObjCFramework, BinaryLibrary) would go to separate hierarchy: KLibBasedCompilation.
            if (cacheMode.useStaticCacheForDistributionLibraries && tryPassSystemCacheDirectory) {
                // Instead of directly passing system cache directory (which depends on a lot of different compiler options),
                // just pass auto cacheable directory which will force the compiler to select and use proper system cache directory.
                when (targets.testTarget) {
                    // MinGW platform libraries are not cacheable due to historical reasons, so we cache only stdlib.
                    KonanTarget.MINGW_X64 -> add("-Xauto-cache-from=${this@BasicCompilation.home.librariesDir}/common")
                    else -> add("-Xauto-cache-from=${this@BasicCompilation.home.librariesDir}")
                }
                add("-Xbackend-threads=1") // The tests are run in parallel already, don't add more here.
                add("-Xbinary=enableReleaseBinaryCache=true")
            }
            add(dependencies.uniqueCacheDirs) { libraryCacheDir -> "-Xcache-directory=${libraryCacheDir.path}" }
        }
    }

    private fun ArgsBuilder.applyFreeArgs() {
        // In TWO_STAGE_MULTI_MODULE mode, source->framework compilation is split to two stages, (or even three, if cache are involved)
        // - `source -> klib` stage,
        // - `klib -> static_cache stage(if caches enabled) and
        // - klib+static_cache -> framework
        // option `-Xstatic-framework` can be supplied only to last stage, so must be filtered out for other stages
        fun BasicCompilation<*>.isNotApplicableOptionStaticFramework(it: String) =
            it == "-Xstatic-framework" && this !is ObjCFrameworkCompilation

        // Lazy headers must be generated only during 1st stage, where actual source files are passed.
        // If allowed for later stages -> incomplete lazy header would overwrite full lazy header generated during 1st stage, which would fail the test.
        fun isNotApplicableOptionEmitLazy(it: String) =
            sourceModules.isEmpty() && it.startsWith("-Xemit-lazy-objc-header=")

        add(freeCompilerArgs.compilerArgs
                .filterNot(::isNotApplicableOptionEmitLazy)
                .filterNot(::isNotApplicableOptionStaticFramework)
        )
    }

    private fun ArgsBuilder.applyCompilerPlugins() {
        add(compilerPlugins.compilerPluginJars) { compilerPluginJar -> "-Xplugin=${compilerPluginJar.path}" }
    }

    private fun ArgsBuilder.applySources() {
        addFlattenedTwice(sourceModules, { it.files }) { it.location.path }
    }

    // Explicitly set the IR module name when no test grouping is performed.
    private fun ArgsBuilder.applyModuleName() {
        if ("-module-name" in this)
            return // Don't overwrite the specially passed module name.

        val mainSourceModule: TestModule? = when {
            // Single test module -> single IR module.
            sourceModules.size == 1 -> sourceModules.first()

            // There can be test modules representing KMP-common modules that do not materialize
            // into separate IR modules. So, it's necessary to exclude them.
            else -> buildSet {
                addAll(sourceModules)
                removeAll(sourceModules.flatMapToSet { it.allDependsOnDependencies })
            }.singleOrNull()
        }

        if (mainSourceModule !is TestModule.Exclusive)
            return

        val testKind = mainSourceModule.testCase.kind
        if (testKind == TestKind.STANDALONE ||
            testKind == TestKind.STANDALONE_NO_TR ||
            testKind == TestKind.STANDALONE_LLDB ||
            testKind == TestKind.STANDALONE_STEPPING
        ) {
            add("-module-name", mainSourceModule.name)
        }
    }

    protected open fun postCompileCheck() = Unit

    private fun doCompile(): TestCompilationResult.ImmediateResult<out A> {
        val compilerArgs = getCompilerArgs()

        val loggedCompilerInput = LoggedData.CompilerInput(sourceModules)
        val loggedCompilerParameters = LoggedData.CompilerParameters(home, compilerArgs)

        val [loggedCompilerCall: LoggedData, result: TestCompilationResult.ImmediateResult<out A>] = try {
            val compilerToolCallResult = when (compilerOutputInterceptor) {
                CompilerOutputInterceptor.DEFAULT -> callCompiler(
                    compilerArgs = compilerArgs,
                    kotlinNativeClassLoader = classLoader.classLoader
                )
                CompilerOutputInterceptor.NONE -> callCompilerWithoutOutputInterceptor(
                    compilerArgs = compilerArgs,
                    kotlinNativeClassLoader = classLoader.classLoader
                )
            }

            (val exitCode, val compilerOutput = toolOutput, val compilerOutputHasErrors = toolOutputHasErrors, val duration) = compilerToolCallResult

            val loggedCompilationToolCall = LoggedData.CompilationToolCall(
                "COMPILER",
                loggedCompilerInput,
                loggedCompilerParameters,
                exitCode,
                compilerOutput,
                compilerOutputHasErrors,
                duration
            )

            val result = if (exitCode != ExitCode.OK || compilerOutputHasErrors)
                TestCompilationResult.CompilationToolFailure(loggedCompilationToolCall)
            else
                TestCompilationResult.Success(expectedArtifact, loggedCompilationToolCall)

            loggedCompilationToolCall to result
        } catch (unexpectedThrowable: Throwable) {
            val loggedFailure = LoggedData.CompilationToolCallUnexpectedFailure(loggedCompilerParameters, unexpectedThrowable)
            val result = TestCompilationResult.UnexpectedFailure(loggedFailure)

            loggedFailure to result
        }

        expectedArtifact.logFile.writeText(loggedCompilerCall.toString())

        postCompileCheck()

        return result
    }

    fun getCompilerArgs() = buildArgs {
        applyCommonArgs()
        applySpecificArgs(this)
        applyDependencies(this)
        applyFreeArgs()
        applyCompilerPlugins()
        applyModuleName()
        applySources()
    }
}

abstract class SourceBasedCompilation<A : TestCompilationArtifact>(
    targets: KotlinNativeTargets,
    home: KotlinNativeHome,
    classLoader: KotlinNativeClassLoader,
    protected val optimizationMode: OptimizationMode,
    compilerOutputInterceptor: CompilerOutputInterceptor,
    threadStateChecker: ThreadStateChecker,
    sanitizer: Sanitizer,
    gcType: GCType,
    gcScheduler: GCScheduler,
    allocator: Allocator,
    compressedRefs: CompressedRefs,
    cacheMode: CacheMode,
    platformLibs: PlatformLibs,
    binaryOptions: ExplicitBinaryOptions,
    freeCompilerArgs: TestCompilerArgs,
    compilerPlugins: CompilerPlugins,
    override val sourceModules: Collection<TestModule>,
    dependencies: CategorizedDependencies,
    expectedArtifact: A
) : BasicCompilation<A>(
    targets = targets,
    home = home,
    classLoader = classLoader,
    optimizationMode = optimizationMode,
    compilerOutputInterceptor = compilerOutputInterceptor,
    platformLibs = platformLibs,
    binaryOptions = binaryOptions,
    freeCompilerArgs = freeCompilerArgs,
    compilerPlugins = compilerPlugins,
    cacheMode = cacheMode,
    dependencies = dependencies,
    expectedArtifact = expectedArtifact,
    threadStateChecker = threadStateChecker,
    sanitizer = sanitizer,
    gcType = gcType,
    gcScheduler = gcScheduler,
    allocator = allocator,
    compressedRefs = compressedRefs,
) {
    override fun applySpecificArgs(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        applyK2MPPArgs(this)
    }

    override fun applyDependencies(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        dependencies.friends.takeIf(Collection<*>::isNotEmpty)?.let { friends ->
            add("-friend-modules", friends.joinToString(File.pathSeparator) { friend -> friend.path })
            addFlattened(friends) { friend -> listOf("-l", friend.path) }
        }
        add(dependencies.includedLibraries) { include -> "-Xinclude=${include.path}" }
        applyIncrementalCompilationArgs()
        super.applyDependencies(argsBuilder)
    }

    private fun ArgsBuilder.applyIncrementalCompilationArgs() {
        if (!cacheMode.useIncrementalCompilation) return
        // IC only affects the backend, so it's useless for LibraryCompilation (see BasicCompilation.applyDependencies).
        if (this@SourceBasedCompilation is LibraryCompilation) return
        // Some tests (e.g. AbstractNativeIncrementalCompilationTest) manage IC themselves.
        if ("-Xenable-incremental-compilation" in freeCompilerArgs.compilerArgs) return

        // A separate IC cache directory per compilation: user library caches are keyed only by the library name,
        // so tests running in parallel must not share it.
        val icCacheDir = expectedArtifact.logFile.resolveSibling("${expectedArtifact.logFile.nameWithoutExtension}.ic-cache")
        icCacheDir.mkdirs()
        add("-Xenable-incremental-compilation", "-Xic-cache-dir=${icCacheDir.absolutePath}")

        // The same  KGP does: libraries from the Gradle dependency caches (e.g. Maven dependencies of the compiler plugin tests)
        // are external, so they get monolithic caches. Any other library, including the ones built by the tests, is subject to IC.
        add(cacheMode.externalLibrariesRoots) { root -> "-Xauto-cache-from=${root.path}" }
    }

    private fun applyK2MPPArgs(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        if (freeCompilerArgs.compilerArgs.any { it == "-XXLanguage:+MultiPlatformProjects" }) {
            sourceModules.mapToSet { "-Xfragments=${it.name}" }
                .sorted().forEach { add(it) }
            sourceModules.flatMapToSet { module -> module.directDependsOnDependencies.map { "-Xfragment-refines=${module.name}:${it.name}" } }
                .sorted().forEach { add(it) }
            sourceModules.flatMapToSet { module -> module.files.map { "-Xfragment-sources=${module.name}:${it.location.path}" } }
                .sorted().forEach { add(it) }
        }
    }
}

class LibraryCompilation(
    settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    sourceModules: Collection<TestModule>,
    dependencies: Iterable<TestCompilationDependency<*>>,
    expectedArtifact: KLIB
) : SourceBasedCompilation<KLIB>(
    targets = settings.get(),
    home = settings.get(),
    classLoader = settings.get(),
    optimizationMode = settings.get(),
    compilerOutputInterceptor = settings.get(),
    threadStateChecker = settings.get(),
    sanitizer = settings.get(),
    gcType = settings.get(),
    gcScheduler = settings.get(),
    allocator = settings.get(),
    compressedRefs = settings.get(),
    cacheMode = settings.get(),
    platformLibs = settings.get(),
    binaryOptions = settings.get(),
    freeCompilerArgs = freeCompilerArgs,
    compilerPlugins = settings.get(),
    sourceModules = sourceModules,
    dependencies = CategorizedDependencies(dependencies),
    expectedArtifact = expectedArtifact
) {
    private val useHeaders: Boolean = settings.get<CacheMode>().useHeaders

    override fun applySpecificArgs(argsBuilder: ArgsBuilder) = with(argsBuilder) {
        add(
            "-produce", "library",
            "-output", expectedArtifact.path,
        )
        if (useHeaders) {
            add("-Xheader-klib-path=${expectedArtifact.headerKlib.path}")
        }
        super.applySpecificArgs(argsBuilder)
    }

    override fun applyDependencies(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        super.applyDependencies(argsBuilder)
        addFlattened(dependencies.libraries) { library ->
            listOf(
                "-l",
                library.headerKlib.takeIf { useHeaders && it.exists() }?.path ?: library.path
            )
        }
    }
}

class ObjCFrameworkCompilation(
    settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    sourceModules: Collection<TestModule>,
    dependencies: Iterable<TestCompilationDependency<*>>,
    expectedArtifact: ObjCFramework,
    val exportedLibraries: Iterable<KLIB> = emptyList(),
) : SourceBasedCompilation<ObjCFramework>(
    targets = settings.get(),
    home = settings.get(),
    classLoader = settings.get(),
    optimizationMode = settings.get(),
    compilerOutputInterceptor = settings.get(),
    threadStateChecker = settings.get(),
    sanitizer = settings.get(),
    gcType = settings.get(),
    gcScheduler = settings.get(),
    allocator = settings.get(),
    compressedRefs = settings.get(),
    cacheMode = settings.get(),
    platformLibs = settings.get(),
    binaryOptions = settings.get(),
    freeCompilerArgs = freeCompilerArgs,
    compilerPlugins = settings.get(),
    sourceModules = sourceModules,
    dependencies = CategorizedDependencies(dependencies),
    expectedArtifact = expectedArtifact
) {
    override fun applySpecificArgs(argsBuilder: ArgsBuilder) = with(argsBuilder) {
        add(
            "-produce", "framework",
            "-output", expectedArtifact.frameworkDir.absolutePath,
        )
        applyMinidumpArgs()
        super.applySpecificArgs(argsBuilder)
    }

    override fun applyDependencies(argsBuilder: ArgsBuilder) = with(argsBuilder) {
        addFlattened(dependencies.libraries) { library -> listOf("-l", library.path) }
        exportedLibraries.forEach {
            assertTrue(it in dependencies.libraries)
            add("-Xexport-library=${it.path}")
        }
        super.applyDependencies(argsBuilder)
    }
}

class BinaryLibraryCompilation(
    settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    sourceModules: Collection<TestModule>,
    dependencies: Iterable<TestCompilationDependency<*>>,
    expectedArtifact: BinaryLibrary,
    private val kind: BinaryLibraryKind,
) : SourceBasedCompilation<BinaryLibrary>(
    targets = settings.get(),
    home = settings.get(),
    classLoader = settings.get(),
    optimizationMode = settings.get(),
    compilerOutputInterceptor = settings.get(),
    threadStateChecker = settings.get(),
    sanitizer = settings.get(),
    gcType = settings.get(),
    gcScheduler = settings.get(),
    allocator = settings.get(),
    compressedRefs = settings.get(),
    cacheMode = settings.get(),
    platformLibs = settings.get(),
    binaryOptions = settings.get(),
    freeCompilerArgs = freeCompilerArgs,
    compilerPlugins = settings.get(),
    sourceModules = sourceModules,
    dependencies = CategorizedDependencies(dependencies),
    expectedArtifact = expectedArtifact
) {
    private val cinterfaceMode = settings.get<CInterfaceMode>().compilerFlag

    override fun applySpecificArgs(argsBuilder: ArgsBuilder) = with(argsBuilder) {
        if (kind == BinaryLibraryKind.DYNAMIC && targets.testTarget.family == Family.MINGW) {
            val implib = expectedArtifact.libraryFile.run {
                resolveSibling("${name}.a")
            }
            add("-linker-option", "-Wl,--out-implib,${implib.absolutePath}")
        }
        val libraryKind = when (kind) {
            BinaryLibraryKind.STATIC -> "static"
            BinaryLibraryKind.DYNAMIC -> "dynamic"
        }
        add(
            "-produce", libraryKind,
            "-output", expectedArtifact.libraryFile.absolutePath,
            cinterfaceMode
        )
        super.applySpecificArgs(argsBuilder)
    }

    override fun applyDependencies(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        super.applyDependencies(argsBuilder)
        addFlattened(dependencies.libraries) { library -> listOf("-l", library.path) }
    }
}

class GivenLibraryCompilation(givenArtifact: KLIB) : TestCompilation<KLIB>() {
    override val result = TestCompilationResult.Success(givenArtifact, LoggedData.NoopCompilerCall(givenArtifact.klibFile))
}

class CInteropCompilation(
    settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    defFile: File,
    sources: List<File> = emptyList(),
    dependencies: Iterable<TestCompilationDependency<KLIB>>,
    includeDirectories: List<File> = [defFile.parentFile],
    expectedArtifact: KLIB,
    noDefaultLibs: Boolean = true,
) : TestCompilation<KLIB>() {
    private val targets: KotlinNativeTargets = settings.get()
    private val classLoader: KotlinNativeClassLoader = settings.get()

    override val result: TestCompilationResult<out KLIB> by lazy {
        val staticLibraries = sources.map {
            compileWithClangToStaticLibrary(
                settings,
                clangMode = when (it.extension) {
                    "c", "m" -> ClangMode.C
                    "cpp", "mm" -> ClangMode.CXX
                    else -> error("unexpected file extension: $it")
                },
                sourceFiles = listOf(it),
                outputFile = expectedArtifact.klibFile.resolveSibling("${it.nameWithoutExtension}.a"),
                includeDirectories = includeDirectories,
                additionalClangFlags = listOf(
                    if (freeCompilerArgs.objcArc) {
                        "-fobjc-arc"
                    } else {
                        "-fno-objc-arc"
                    }
                )
            ).assertSuccess().resultingArtifact.libraryFile
        }

        val args = buildList {
            add("-def")
            add(defFile.canonicalPath)
            val sdk = targets.customSdk
            add(if (sdk == null) "-target" else "-Xcustom-sdk")
            add(sdk?.root?.path ?: targets.testTarget.name)
            add("-o")
            add(expectedArtifact.klibFile.canonicalPath)
            if (noDefaultLibs) {
                add("-no-default-libs")
            }
            addAll(provisionedXcodeCInteropArgs)
            dependencies.forEach {
                add("-l")
                add(it.artifact.path)
            }
            addAll(freeCompilerArgs.cinteropArgs)
            staticLibraries.forEach {
                add("-libraryPath")
                add(it.parentFile.absolutePath)
                add("-staticLibrary")
                add(it.name)
            }
            includeDirectories.forEach {
                add("-compiler-option")
                add("-I$it")
            }

            // Don't reuse the system-wide module cache to make the test run more predictably.
            // See also KT-68254 and KT-85815.
            val modulesCache = expectedArtifact.klibFile.resolveSibling("modulesCache")
            add("-compiler-option")
            add("-fmodules-cache-path=${modulesCache.absolutePath}")
        }

        val loggedCInteropParameters = LoggedData.CInteropParameters(args, defFile)
        val [loggedCall: LoggedData, immediateResult: TestCompilationResult.ImmediateResult<out KLIB>] = try {
            (
                val exitCode, val cinteropOutput = toolOutput, val cinteropOutputHasErrors = toolOutputHasErrors, val duration
            ) =
                invokeCInterop(
                    classLoader.classLoader,
                    expectedArtifact.klibFile.toPath(),
                    args.toTypedArray()
                )

            val loggedInteropCall = LoggedData.CompilationToolCall(
                toolName = "CINTEROP",
                input = null,
                parameters = loggedCInteropParameters,
                exitCode = exitCode,
                toolOutput = cinteropOutput,
                toolOutputHasErrors = cinteropOutputHasErrors,
                duration = duration
            )
            val res = if (exitCode != ExitCode.OK || cinteropOutputHasErrors)
                TestCompilationResult.CompilationToolFailure(loggedInteropCall)
            else
                TestCompilationResult.Success(expectedArtifact, loggedInteropCall)

            loggedInteropCall to res
        } catch (unexpectedThrowable: Throwable) {
            val loggedFailure = LoggedData.CompilationToolCallUnexpectedFailure(loggedCInteropParameters, unexpectedThrowable)
            val res = TestCompilationResult.UnexpectedFailure(loggedFailure)

            loggedFailure to res
        }
        expectedArtifact.logFile.writeText(loggedCall.toString())

        immediateResult
    }
}

class SwiftCompilation<T : TestCompilationArtifact>(
    testRunSettings: Settings,
    sources: List<File>,
    expectedArtifact: T,
    swiftExtraOpts: List<String>,
    outputFile: (T) -> File,
    minOSVersion: String? = null,
) : TestCompilation<T>() {
    override val result: TestCompilationResult<out T> by lazy {
        val configs = testRunSettings.configurables as AppleConfigurables
        val effectiveOSVersion = minOSVersion?.let {
            maxOf(minOSVersion, configs.osVersionMin, compareBy({ it.substringBefore(".").toInt() }, { it.substringAfter(".").toInt() }))
        } ?: configs.osVersionMin
        val swiftTarget = configs.targetTriple.withOSVersion(effectiveOSVersion).toString()

        val optimizationModeFlags = swiftcOptimizationModeFlags(testRunSettings.get<OptimizationMode>())

        val args = buildList {
            addAll(
                listOf(
                    "-sdk", configs.absoluteTargetSysRoot,
                    "-target", swiftTarget,
                    "-o", outputFile(expectedArtifact).absolutePath,
                    "-g", // Xcode seems to pass -g even for optimized builds by default.
                    "-Xcc", "-Werror", // To fail compilation on warnings in framework header.
                )
            )
            if (configs.targetTriple.isMacabi) {
                addAll(
                    // Since the sysroot is for macOS, we should point the compiler to the directory with iOS system frameworks.
                    listOf(
                        "-Fsystem", "${configs.absoluteTargetSysRoot}/System/iOSSupport/System/Library/Frameworks",
                        "-Xcc", "-isystem", "-Xcc", "${configs.absoluteTargetSysRoot}/System/iOSSupport/usr/include",
                    )
                )
            }
            addAll(sources.map { it.absolutePath })
            addAll(optimizationModeFlags)
            addAll(swiftExtraOpts)
        }

        val loggedSwiftCParameters = LoggedData.SwiftCParameters(args, sources)
        val [loggedCall: LoggedData, immediateResult: TestCompilationResult.ImmediateResult<out T>] = try {
            (val exitCode, val swiftcOutput = toolOutput, val swiftcOutputHasErrors = toolOutputHasErrors, val duration) = invokeSwiftC(
                testRunSettings,
                args
            )

            val loggedSwiftCCall = LoggedData.CompilationToolCall(
                toolName = "SWIFTC",
                input = null,
                parameters = loggedSwiftCParameters,
                exitCode = exitCode,
                toolOutput = swiftcOutput,
                toolOutputHasErrors = swiftcOutputHasErrors,
                duration = duration
            )
            val res = if (exitCode != ExitCode.OK || swiftcOutputHasErrors)
                TestCompilationResult.CompilationToolFailure(loggedSwiftCCall)
            else
                TestCompilationResult.Success(expectedArtifact, loggedSwiftCCall)

            loggedSwiftCCall to res
        } catch (unexpectedThrowable: Throwable) {
            val loggedFailure = LoggedData.CompilationToolCallUnexpectedFailure(loggedSwiftCParameters, unexpectedThrowable)
            val res = TestCompilationResult.UnexpectedFailure(loggedFailure)

            loggedFailure to res
        }
        expectedArtifact.logFile.writeText(loggedCall.toString())
        immediateResult
    }

    // This function tries to mimic Xcode default behavior,
    // so that we test the same Kotlin+Swift flags combination as used in production.
    private fun swiftcOptimizationModeFlags(optimizationMode: OptimizationMode): List<String> {
        return when (optimizationMode) {
            OptimizationMode.DEBUG -> listOf(
                "-Xcc", "-DDEBUG=1", // -DDEBUG=1 for Clang, e.g. for C and Objective-C code
                "-D", "DEBUG", // for Swift
                "-Onone", // Optimization level
            )
            OptimizationMode.OPT -> listOf("-enable-default-cmo", "-O")
            OptimizationMode.NO -> emptyList()
        }
        // TODO: swiftc has more variants of optimization flags, see
        //   https://youtrack.jetbrains.com/issue/KT-65436/K-N-ObjCExport-tests-use-various-optimization-flags-for-swiftc
    }
}

abstract class FinalBinaryCompilation<A : TestCompilationArtifact>(
    settings: Settings,
    cacheMode: CacheMode,
    freeCompilerArgs: TestCompilerArgs,
    sourceModules: Collection<TestModule>,
    dependencies: Iterable<TestCompilationDependency<*>>,
    expectedArtifact: A,
    override val tryPassSystemCacheDirectory: Boolean = true,
) : SourceBasedCompilation<A>(
    targets = settings.get(),
    home = settings.get(),
    classLoader = settings.get(),
    optimizationMode = settings.get(),
    compilerOutputInterceptor = settings.get(),
    threadStateChecker = settings.get(),
    sanitizer = settings.get(),
    gcType = settings.get(),
    gcScheduler = settings.get(),
    allocator = settings.get(),
    compressedRefs = settings.get(),
    cacheMode = cacheMode,
    platformLibs = settings.get(),
    binaryOptions = settings.get(),
    freeCompilerArgs = freeCompilerArgs,
    compilerPlugins = settings.get(),
    sourceModules = sourceModules,
    dependencies = CategorizedDependencies(dependencies),
    expectedArtifact = expectedArtifact
) {
    override fun applyDependencies(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        super.applyDependencies(argsBuilder)
        addFlattened(dependencies.libraries) { library -> listOf("-l", library.path) }
    }

    override fun applySpecificArgs(argsBuilder: ArgsBuilder) {
        super.applySpecificArgs(argsBuilder)
        argsBuilder.applyMinidumpArgs()
    }
}

class ExecutableCompilation(
    settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    sourceModules: Collection<TestModule>,
    private val extras: Extras,
    dependencies: Iterable<TestCompilationDependency<*>>,
    expectedArtifact: Executable,
    tryPassSystemCacheDirectory: Boolean = true,
) : FinalBinaryCompilation<Executable>(
    settings = settings,
    cacheMode = settings.get(),
    freeCompilerArgs = freeCompilerArgs,
    sourceModules = sourceModules,
    dependencies = dependencies,
    expectedArtifact = expectedArtifact,
    tryPassSystemCacheDirectory
) {
    private val partialLinkageConfig: UsedPartialLinkageConfig = settings.get()

    override fun applySpecificArgs(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        add(
            "-produce", "program",
            "-output", expectedArtifact.path
        )
        when (extras) {
            is NoTestRunnerExtras -> extras.entryPoint?.let {
                add("-entry", it)
            }
            is WithTestRunnerExtras -> {
                val testDumpFile: File? = if (sourceModules.isEmpty()
                    && dependencies.includedLibraries.isNotEmpty()
                    && cacheMode.useStaticCacheForUserLibraries
                ) {
                    // If there are no source modules passed to the compiler, but there is an included library with the static cache, then
                    // this should be two-stage test mode: Test functions are already stored in the included library, and they should
                    // already have been dumped during generation of library's static cache.
                    null // No, don't need to dump tests.
                } else {
                    expectedArtifact.testDumpFile // Yes, need to dump tests.

                }

                applyTestRunnerSpecificArgs(extras, testDumpFile)
            }
        }
        applyPartialLinkageArgs(partialLinkageConfig)
        applyFileCheckArgs(expectedArtifact.fileCheckStage, expectedArtifact.fileCheckDump)
        super.applySpecificArgs(argsBuilder)
    }

    override fun postCompileCheck() {
        expectedArtifact.testDumpFile.assertTestDumpFileNotEmptyIfExists()
    }

    companion object {
        internal fun ArgsBuilder.applyTestRunnerSpecificArgs(extras: WithTestRunnerExtras, testDumpFile: File?) {
            val testRunnerArg = when (extras.runnerType) {
                TestRunnerType.DEFAULT -> "-generate-test-runner"
                TestRunnerType.NO_EXIT -> "-generate-no-exit-test-runner"
            }
            add(testRunnerArg)
            testDumpFile?.let { add("-Xdump-tests-to=$it") }
        }

        internal fun File.assertTestDumpFileNotEmptyIfExists() {
            if (exists()) {
                useLines { lines ->
                    assertTrue(lines.filter(String::isNotBlank).any()) { "Test dump file is empty: $this" }
                }
            }
        }

        internal fun ArgsBuilder.applyPartialLinkageArgs(partialLinkageConfig: UsedPartialLinkageConfig) {
            add("-Xpartial-linkage-loglevel=${partialLinkageConfig.config.logLevel.name.lowercase()}")
        }

        internal fun ArgsBuilder.applyFileCheckArgs(fileCheckStage: String?, fileCheckDump: File?) =
            fileCheckStage?.let {
                add("-Xsave-llvm-ir-after=$it")
                add("-Xsave-llvm-ir-directory=${fileCheckDump!!.parent}")
            }
    }
}

class StaticCacheCompilation(
    settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    private val options: Options,
    dependencies: Iterable<TestCompilationDependency<*>>,
    private val createHeaderCache: Boolean = false,
    expectedArtifact: KLIBStaticCache
) : BasicCompilation<KLIBStaticCache>(
    targets = settings.get(),
    home = settings.get(),
    classLoader = settings.get(),
    optimizationMode = settings.get(),
    compilerOutputInterceptor = settings.get(),
    platformLibs = settings.get(),
    binaryOptions = settings.get(),
    freeCompilerArgs = freeCompilerArgs,
    compilerPlugins = settings.get(),
    cacheMode = settings.get(),
    dependencies = CategorizedDependencies(dependencies),
    expectedArtifact = expectedArtifact,
    threadStateChecker = settings.get(),
    sanitizer = settings.get(),
    gcType = settings.get(),
    gcScheduler = settings.get(),
    allocator = settings.get(),
    compressedRefs = settings.get(),
) {
    sealed interface Options {
        object Regular : Options
        class ForIncludedLibraryWithTests(val expectedExecutableArtifact: Executable, val extras: WithTestRunnerExtras) : Options
    }

    override val sourceModules get() = emptyList<TestModule>()


    private val partialLinkageConfig: UsedPartialLinkageConfig = settings.get()

    private val useHeaders: Boolean = settings.get<CacheMode>().useHeaders

    override fun applySpecificArgs(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        add("-produce", if (createHeaderCache) "header_cache" else "static_cache")

        when (options) {
            is Options.Regular -> Unit /* Nothing to do. */
            is Options.ForIncludedLibraryWithTests -> {
                applyTestRunnerSpecificArgs(options.extras, options.expectedExecutableArtifact.testDumpFile)
                add("-Xinclude=${dependencies.libraryToCache.path}")
            }
        }

        // The following line adds "-Xembed-bitcode-marker" for certain iOS device targets:
        add(home.properties.resolvablePropertyList("additionalCacheFlags", suffix = targets.testTarget.visibleName))
        add(
            "-Xadd-cache=${dependencies.libraryToCache.path}",
            "-Xcache-directory=${expectedArtifact.cacheDir.path}",
        )

        applyPartialLinkageArgs(partialLinkageConfig)
        applyFileCheckArgs(expectedArtifact.fileCheckStage, expectedArtifact.fileCheckDump)
    }

    override fun applyDependencies(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        dependencies.friends.takeIf(Collection<*>::isNotEmpty)?.let { friends ->
            add("-friend-modules", friends.joinToString(File.pathSeparator) { friend -> friend.getHeaderKlibPathOrDefaultPath() })
        }
        addFlattened(dependencies.cachedLibraries) { lib -> listOf("-l", lib.klib.getHeaderKlibPathOrDefaultPath()) }
        super.applyDependencies(argsBuilder)
    }

    override fun postCompileCheck() {
        (options as? Options.ForIncludedLibraryWithTests)?.expectedExecutableArtifact?.testDumpFile?.assertTestDumpFileNotEmptyIfExists()
    }

    private fun KLIB.getHeaderKlibPathOrDefaultPath(): String = headerKlib.takeIf { useHeaders && it.exists() }?.path ?: path
}

internal class TestBundleCompilation(
    val settings: Settings,
    freeCompilerArgs: TestCompilerArgs,
    sourceModules: Collection<TestModule>,
    private val extras: Extras,
    dependencies: Iterable<TestCompilationDependency<*>>,
    expectedArtifact: XCTestBundle,
    tryPassSystemCacheDirectory: Boolean = true,
) : FinalBinaryCompilation<XCTestBundle>(
    settings,
    settings.get(),
    freeCompilerArgs,
    sourceModules,
    dependencies,
    expectedArtifact,
    tryPassSystemCacheDirectory
) {
    private val partialLinkageConfig: UsedPartialLinkageConfig = settings.get()

    override val irValidationCompilerOptions: List<String> = listOf(
        "-Xverify-ir=warning",
        "-Xphases-to-validate-after=all"
    )

    override fun applySpecificArgs(argsBuilder: ArgsBuilder): Unit = with(argsBuilder) {
        add(
            "-produce", "test_bundle",
            "-linker-option", "-F" + settings.get<XCTestRunner>().frameworksPath,
            "-output", expectedArtifact.bundleDir.path,
            "-Xbinary=bundleId=com.jetbrains.kotlin.${expectedArtifact.bundleDir.nameWithoutExtension}"
        )
        when (extras) {
            is NoTestRunnerExtras -> error("XCTest supports only TestRunner extras")
            is WithTestRunnerExtras -> {
                val testDumpFile: File? = if (sourceModules.isEmpty()
                    && dependencies.includedLibraries.isNotEmpty()
                    && cacheMode.useStaticCacheForUserLibraries
                ) {
                    // If there are no source modules passed to the compiler, but there is an included library with the static cache, then
                    // this should be two-stage test mode: Test functions are already stored in the included library, and they should
                    // already have been dumped during generation of library's static cache.
                    null // No, don't need to dump tests.
                } else {
                    expectedArtifact.testDumpFile // Yes, need to dump tests.
                }
                applyTestRunnerSpecificArgs(extras, testDumpFile)
            }
        }
        applyPartialLinkageArgs(partialLinkageConfig)
        applyFileCheckArgs(expectedArtifact.fileCheckStage, expectedArtifact.fileCheckDump)
        super.applySpecificArgs(argsBuilder)
    }

    override fun postCompileCheck() {
        expectedArtifact.testDumpFile.assertTestDumpFileNotEmptyIfExists()
    }

    companion object {
        internal fun ArgsBuilder.applyTestRunnerSpecificArgs(extras: WithTestRunnerExtras, testDumpFile: File?) {
            val testRunnerArg = when (extras.runnerType) {
                TestRunnerType.DEFAULT -> "-generate-test-runner"
                TestRunnerType.NO_EXIT -> error("${extras.runnerType} runner is not supported in XCTest execution")
            }
            add(testRunnerArg)
            testDumpFile?.let { add("-Xdump-tests-to=$it") }
        }
    }
}

class CategorizedDependencies(uncategorizedDependencies: Iterable<TestCompilationDependency<*>>) {
    val failures: Set<TestCompilationResult.Failure> by lazy {
        uncategorizedDependencies.flatMapToSet { dependency ->
            when (val result = (dependency as? TestCompilation<*>)?.result) {
                is TestCompilationResult.Failure -> listOf(result)
                is TestCompilationResult.DependencyFailures -> result.causes
                is TestCompilationResult.Success -> emptyList()
                null -> emptyList()
            }
        }
    }

    val libraries: List<KLIB> by lazy { uncategorizedDependencies.collectArtifacts<KLIB, Library>() }
    val friends: List<KLIB> by lazy { uncategorizedDependencies.collectArtifacts<KLIB, FriendLibrary>() }
    val includedLibraries: List<KLIB> by lazy { uncategorizedDependencies.collectArtifacts<KLIB, IncludedLibrary>() }

    val cachedLibraries: List<KLIBStaticCache> by lazy { uncategorizedDependencies.collectArtifacts<KLIBStaticCache, LibraryStaticCache>() }

    val libraryToCache: KLIB by lazy {
        val libraries: List<KLIB> = buildList {
            this += libraries
            this += includedLibraries
            if (isEmpty()) this += friends // Friends should be ignored if they come with the main library.
        }
        libraries.singleOrNull()
            ?: fail { "Only one library is expected as input for ${StaticCacheCompilation::class.java}, found: $libraries" }
    }

    val uniqueCacheDirs: Set<File> by lazy {
        cachedLibraries.mapToSet { it.cacheDir } // Avoid repeating the same directory more than once.
    }

    private inline fun <reified A : TestCompilationArtifact, reified T : TestCompilationDependencyType<A>> Iterable<TestCompilationDependency<*>>.collectArtifacts(): List<A> {
        return mapNotNull { dependency -> if (dependency.type is T) dependency.artifact as A else null }
    }
}

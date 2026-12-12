/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal

import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.CommandLineArgumentProvider
import org.gradle.work.Incremental
import org.gradle.work.InputChanges
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import org.jetbrains.kotlin.gradle.internal.kapt.classloaders.ClassLoadersCache
import org.jetbrains.kotlin.gradle.internal.kapt.classloaders.JdkOnlyParentClassLoader
import org.jetbrains.kotlin.gradle.internal.kapt.classloaders.rootOrSelf
import org.jetbrains.kotlin.gradle.internal.kapt.incremental.KaptIncrementalChanges
import org.jetbrains.kotlin.gradle.dsl.KaptStubGenerationScheme
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.tasks.Kapt
import org.jetbrains.kotlin.gradle.tasks.cleanOutputsAndLocalState
import org.jetbrains.kotlin.gradle.tasks.toSingleCompilerPluginOptions
import org.jetbrains.kotlin.gradle.utils.getJdkClassesRoots
import org.jetbrains.kotlin.gradle.utils.listPropertyWithConvention
import org.jetbrains.kotlin.gradle.utils.propertyWithConvention
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import org.slf4j.LoggerFactory
import java.io.File
import java.io.Serializable
import java.net.URL
import java.net.URLClassLoader
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@CacheableTask
abstract class KaptWithoutKotlincTask @Inject constructor(
    objectFactory: ObjectFactory,
    private val providerFactory: ProviderFactory,
    private val workerExecutor: WorkerExecutor,
) : KaptTask(objectFactory), Kapt, UsesKotlinToolingDiagnostics {

    @get:Input
    var classLoadersCacheSize: Int = 0

    @get:Input
    var disableClassloaderCacheForProcessors: Set<String> = emptySet()

    @get:Internal
    internal val detectMemoryLeaks: Property<KaptDetectMemoryLeaksMode> =
        objectFactory.propertyWithConvention(KaptDetectMemoryLeaksMode.STANDARD)

    @get:Input
    var mapDiagnosticLocations: Boolean = false

    @get:Input
    val showProcessorStats: Property<Boolean> = objectFactory.propertyWithConvention(false)

    @get:Input
    val stubGenerationScheme: Property<KaptStubGenerationScheme> =
        objectFactory.propertyWithConvention(KaptStubGenerationScheme.DIRECT)

    @get:Input
    abstract val annotationProcessorFqNames: ListProperty<String>

    @get:Input
    abstract val javacOptions: MapProperty<String, String>

    @get:Internal
    internal val projectDir = project.projectDir

    @get:Input
    val kaptProcessJvmArgs: ListProperty<String> = objectFactory.listPropertyWithConvention(emptyList())

    @get:Input
    val isolateProcessorsFromBuildClasspath: Property<Boolean> = objectFactory.propertyWithConvention(false)

    /**
     * Set with `kapt.classfile.apt`: the stub task's classfiles, its incremental data directory. The processors then run over them and
     * the origin files instead of javac over stubs, unless the stub task wrote Java stubs because the module has Java sources or a
     * processor needs javac. The configuration then registers the switch as an input and sets [classfileAptStubs].
     */
    @get:Internal
    internal abstract val classfileAptClasses: DirectoryProperty

    /**
     * With `kapt.classfile.apt`: the stub task's classfiles and origin files, whose changes drive KAPT's incremental annotation processing
     * over classfiles as the changed stubs drive it over stubs. Empty with the switch off. Declared, not registered at runtime: Gradle
     * reports the changes of declared incremental inputs only, and a change of any other input makes the run non-incremental.
     */
    @get:Incremental
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    internal abstract val classfileAptStubs: ConfigurableFileCollection

    init {
        // Skip annotation processing if no annotation processors were provided.
        onlyIf { task ->
            with(task as KaptWithoutKotlincTask) {
                val isRunTask = !(annotationProcessorFqNames.get().isEmpty() && kaptClasspath.isEmpty())
                if (!isRunTask) task.logger.info("No annotation processors provided. Skip KAPT processing.")
                isRunTask
            }
        }
    }

    private fun getAnnotationProcessorOptions(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        kaptPluginOptions.toSingleCompilerPluginOptions().subpluginOptionsByPluginId[Kapt3GradleSubplugin.KAPT_SUBPLUGIN_ID]?.forEach {
            result[it.key] = it.value
        }
        fun addArgumentsFromProvider(provider: CommandLineArgumentProvider) {
            for (argument in provider.asArguments()) {
                result[argument.removePrefix("-A")] = ""
            }
        }

        @Suppress("DEPRECATION")
        val deprecatedProviders = annotationProcessorOptionProviders
        for (providers in deprecatedProviders) {
            for (provider in (providers as List<*>)) {
                addArgumentsFromProvider(provider as CommandLineArgumentProvider)
            }
        }
        for (provider in annotationProcessorOptionsProviders.get()) {
            addArgumentsFromProvider(provider)
        }

        return result
    }

    @TaskAction
    fun compile(inputChanges: InputChanges) {
        logger.info("Running kapt annotation processing using the Gradle Worker API")
        checkProcessorCachingSetup()
        checkAnnotationProcessorClasspath()

        // With the switch on, the stub task wrote Java stubs instead of origin files if the module has Java sources or a processor needs
        // javac: then this is KAPT3.
        val classfileApt = classfileAptClasses.isPresent
        val overClassfiles = classfileApt && stubsDir.asFile.get().walkTopDown().none { it.isFile && it.name.endsWith(".java") }
        if (classfileApt && !overClassfiles) {
            val hasJavaSources = source.files.any { !it.startsWith(stubsDir.asFile.get()) }
            val reason = if (hasJavaSources) "the module has Java sources" else "a processor needs javac"
            logger.info("Annotation processing over classfiles: the stub task wrote Java stubs ($reason); running javac")
        }
        // KAPT's caches over classfiles and over stubs must not be mixed: the local state records the mode, and a change of the mode
        // rebuilds from scratch. Not with the switch off, nor without incremental annotation processing (no local state, every run
        // rebuilds).
        val classfileAptMarker = incAptCache.orNull?.asFile?.resolve("classfile-apt")?.takeIf { classfileApt }
        if (classfileAptMarker != null && classfileAptMarker.exists() != overClassfiles) cleanOutputsAndLocalState()
        val incrementalChanges = getIncrementalChanges(inputChanges)
        if (overClassfiles) classfileAptMarker?.apply { parentFile.mkdirs() }?.createNewFile()
        val (changedFiles, classpathChanges) = when (incrementalChanges) {
            is KaptIncrementalChanges.Unknown -> Pair(emptyList<File>(), emptyList<String>())
            // Over classfiles, the changed classfiles and origin files stand for the changed stubs.
            is KaptIncrementalChanges.Known -> Pair(
                incrementalChanges.changedSources.toList() +
                        if (overClassfiles) inputChanges.getFileChanges(classfileAptStubs).map { it.file } else emptyList(),
                incrementalChanges.changedClasspathJvmNames
            )
        }

        val compileClasspath = classpath.files.toMutableList()
        if (addJdkClassesToClasspath.get()) {
            compileClasspath.addAll(
                0,
                getJdkClassesRoots(defaultKotlinJavaToolchain.get().buildJvm.get().javaHome.toPath(), isJre = false)
            )
        }

        val kaptFlagsForWorker = mutableSetOf<String>().apply {
            if (verbose.get()) add("VERBOSE")
            if (mapDiagnosticLocations) add("MAP_DIAGNOSTIC_LOCATIONS")
            if (showProcessorStats.get()) add("SHOW_PROCESSOR_STATS")
            if (includeCompileClasspath.get()) add("INCLUDE_COMPILE_CLASSPATH")
            if (incrementalChanges is KaptIncrementalChanges.Known) add("INCREMENTAL_APT")
            if (isolateProcessorsFromBuildClasspath.get()) add("ISOLATE_PROCESSORS_FROM_BUILD_CLASSPATH")
            if (overClassfiles) add("CLASSFILE_APT")
        }

        val optionsForWorker = KaptOptionsForWorker(
            projectDir,
            compileClasspath,
            source.files.toList(),

            changedFiles,
            compiledSources.toList(),
            incAptCache.orNull?.asFile,
            classpathChanges.toList(),

            destinationDir.get().asFile,
            classesDir.get().asFile,
            stubsDir.asFile.get(),

            kaptClasspath.files.toList(),
            kaptExternalClasspath.files.toList(),
            annotationProcessorFqNames.get(),

            getAnnotationProcessorOptions(),
            javacOptions.get(),

            kaptFlagsForWorker,
            stubGenerationScheme.get().optionValue,
            detectMemoryLeaks.get().name,

            disableClassloaderCacheForProcessors,
            classfileAptClasses.orNull?.asFile?.takeIf { overClassfiles },
        )

        val kaptClasspath = kaptJars
        val isolationMode = getWorkerIsolationMode()
        logger.info("Using workers $isolationMode isolation mode to run kapt")
        val toolsJarURLSpec = defaultKotlinJavaToolchain.get()
            .jdkToolsJar.orNull?.toURI()?.toURL()?.toString().orEmpty()

        submitWork(
            isolationMode,
            optionsForWorker,
            toolsJarURLSpec,
            kaptClasspath
        )
    }

    private fun getWorkerIsolationMode(): IsolationMode {
        val toolchainProvider = defaultKotlinJavaToolchain.get()
        val gradleJvm = toolchainProvider.gradleJvm.get()
        // Ensuring Gradle build JDK is set to kotlin toolchain by also comparing javaExecutable paths,
        // as user may set JDK with same major Java version, but from different vendor
        val isRunningOnGradleJvm = gradleJvm.javaVersion == toolchainProvider.javaVersion.get() &&
                gradleJvm.javaExecutable.absolutePath == toolchainProvider.javaExecutable.get().asFile.absolutePath
        val isolationModeStr = getValue("kapt.workers.isolation")?.toLowerCaseAsciiOnly()
        return when {
            (isolationModeStr == null || isolationModeStr == "none") && isRunningOnGradleJvm -> IsolationMode.NONE
            else -> {
                if (isolationModeStr == "none") {
                    logger.warn("Using non-default Kotlin java toolchain - 'kapt.workers.isolation == none' property is ignored!")
                }
                IsolationMode.PROCESS
            }
        }
    }

    private fun submitWork(
        isolationMode: IsolationMode,
        optionsForWorker: KaptOptionsForWorker,
        toolsJarURLSpec: String,
        kaptClasspath: FileCollection
    ) {
        val workQueue = when (isolationMode) {
            IsolationMode.PROCESS -> workerExecutor.processIsolation {
                if (getValue("kapt.workers.log.classloading") == "true") {
                    // for tests
                    it.forkOptions.jvmArgs("-verbose:class")
                }
                kaptProcessJvmArgs.get().run { if (isNotEmpty()) it.forkOptions.jvmArgs(this) }
                it.forkOptions.executable = defaultKotlinJavaToolchain.get()
                    .javaExecutable
                    .asFile.get()
                    .absolutePath
                logger.info("Kapt worker classpath: ${kaptClasspath.toList()}")
            }
            IsolationMode.NONE -> {
                warnAdditionalJvmArgsAreNotUsed(isolationMode)
                workerExecutor.noIsolation()
            }
            IsolationMode.AUTO, IsolationMode.CLASSLOADER -> throw UnsupportedOperationException(
                "Kapt worker compilation does not support class loader isolation. " +
                        "Please use either \"none\" or \"process\" in gradle.properties."
            )
        }

        workQueue.submit(KaptExecutionWorkAction::class.java) {
            it.workerOptions.set(optionsForWorker)
            it.toolsJarURLSpec.set(toolsJarURLSpec)
            it.kaptClasspath.setFrom(kaptClasspath)
            it.classloadersCacheSize.set(classLoadersCacheSize)
            it.isolateProcessorsFromBuildClasspath.set(isolateProcessorsFromBuildClasspath)
        }
    }

    private fun warnAdditionalJvmArgsAreNotUsed(isolationMode: IsolationMode) {
        if (kaptProcessJvmArgs.get().isNotEmpty()) {
            logger.warn("Kapt additional JVM arguments are ignored in '${isolationMode.name}' workers isolation mode")
        }
    }

    private fun getValue(propertyName: String): String? = providerFactory.gradleProperty(propertyName).orNull

    internal interface KaptWorkParameters : WorkParameters {
        val workerOptions: Property<KaptOptionsForWorker>
        val toolsJarURLSpec: Property<String>
        val kaptClasspath: ConfigurableFileCollection
        val classloadersCacheSize: Property<Int>
        val isolateProcessorsFromBuildClasspath: Property<Boolean>
    }

    /**
     * Copied over Gradle deprecated [IsolationMode] enum, so Gradle could remove it.
     */
    internal enum class IsolationMode {
        /**
         * Let Gradle decide, this is the default.
         */
        AUTO,

        /**
         * Don't attempt to isolate the work, use in-process workers.
         */
        NONE,

        /**
         * Isolate the work in it's own classloader, use in-process workers.
         */
        CLASSLOADER,

        /**
         * Isolate the work in a separate process, use out-of-process workers.
         */
        PROCESS
    }

    internal abstract class KaptExecutionWorkAction : WorkAction<KaptWorkParameters> {
        override fun execute() {
            KaptExecution(
                parameters.workerOptions.get(),
                parameters.toolsJarURLSpec.get(),
                parameters.kaptClasspath.toList(),
                parameters.classloadersCacheSize.get(),
                parameters.isolateProcessorsFromBuildClasspath.get()
            ).run()
        }
    }

    private fun checkProcessorCachingSetup() {
        if (includeCompileClasspath.get() && classLoadersCacheSize > 0) {
            reportDiagnostic(
                KotlinToolingDiagnostics.KaptClassLoadersCacheWithCompileClasspathDiscovery(classLoadersCacheSize),
                reportOnce = true,
            )
        }
        // The 'paranoid' mode inspects every classloader right after annotation processing anyway, whatever its lifetime.
        if (classLoadersCacheSize > 0 && detectMemoryLeaks.get() == KaptDetectMemoryLeaksMode.STANDARD) {
            reportDiagnostic(KotlinToolingDiagnostics.KaptMemoryLeakDetectionWithClassLoadersCache(), reportOnce = true)
        }
    }
}


private class KaptExecution @Inject constructor(
    val optionsForWorker: KaptOptionsForWorker,
    val toolsJarURLSpec: String,
    val kaptClasspath: List<File>,
    val classloadersCacheSize: Int,
    val isolateProcessorsFromBuildClasspath: Boolean,
) : Runnable {
    private companion object {
        private const val JAVAC_CONTEXT_CLASS = "com.sun.tools.javac.util.Context"

        private fun ClassLoader.kaptClass(simpleName: String): Class<*> =
            try {
                Class.forName("org.jetbrains.kotlin.kapt.base.$simpleName", true, this)
            } catch (_: ClassNotFoundException) { // in case we have an old plugin version on the classpath
                try {
                    Class.forName("org.jetbrains.kotlin.kapt3.base.$simpleName", true, this)
                } catch (_: ClassNotFoundException) {
                    Class.forName("org.jetbrains.kotlin.base.kapt3.$simpleName", true, this)
                }
            }

        // Keyed by the isolation and by annotation processing over classfiles, whose kapt class loader also loads KGP's ASM.
        private val cachedKaptClassLoaders = ConcurrentHashMap<Pair<Boolean, Boolean>, ClassLoader>()

        private val classLoadersCaches = ConcurrentHashMap<Pair<Boolean, Boolean>, ClassLoadersCache>()
    }

    private val logger = LoggerFactory.getLogger(KaptExecution::class.java)

    private val classfileApt = "CLASSFILE_APT" in optionsForWorker.flags

    override fun run() {
        val kaptClassLoader = getOrCreateKaptClassLoader()
        val classLoadersCacheForExecution = getOrCreateClassLoadersCache(kaptClassLoader)

        val entryClass =
            if (classfileApt) Class.forName("org.jetbrains.kotlin.kapt.classfileapt.ClsKapt", true, kaptClassLoader)
            else kaptClassLoader.kaptClass("Kapt")
        val kaptMethod = entryClass.declaredMethods.single { it.name == "kapt" }
        val executionToken = KaptExecutionToken()
        try {
            kaptMethod.invoke(null, createKaptOptions(kaptClassLoader, executionToken, classLoadersCacheForExecution))
        } finally {
            classLoadersCacheForExecution?.releaseExecutionLocalLoaders(executionToken)
        }
    }

    private fun getOrCreateKaptClassLoader(): ClassLoader =
        cachedKaptClassLoaders.computeIfAbsent(isolateProcessorsFromBuildClasspath to classfileApt) { (isolate, _) ->
            val rootClassLoader = if (isolate) {
                JdkOnlyParentClassLoader(KaptExecution::class.java.classLoader)
            } else {
                findRootClassLoader()
            }
            createKaptClassLoader(rootClassLoader)
        }

    private fun getOrCreateClassLoadersCache(kaptClassLoader: ClassLoader): ClassLoadersCache? {
        if (classloadersCacheSize <= 0) return null

        return classLoadersCaches.computeIfAbsent(isolateProcessorsFromBuildClasspath to classfileApt) { (isolate, _) ->
            logger.info("Initializing KAPT classloaders cache with size = $classloadersCacheSize")
            // When the isolation is enabled, skip the kapt jars in the parent chain of the cached processor
            // classloaders: otherwise kapt's own dependencies (e.g. kotlin-stdlib) leak into annotation
            // processors. Javac and JDK platform classes stay reachable through the kapt classloader's parent.
            val cacheParentClassLoader = if (isolate) {
                kaptClassLoader.parent ?: kaptClassLoader
            } else {
                kaptClassLoader
            }
            ClassLoadersCache(classloadersCacheSize, cacheParentClassLoader)
        }
    }

    private fun createKaptClassLoader(rootClassLoader: ClassLoader): ClassLoader {
        val classLoaderWithToolsJar = if (toolsJarURLSpec.isNotEmpty() && !javacIsAlreadyHere())
            URLClassLoader(arrayOf(URL(toolsJarURLSpec)), rootClassLoader)
        else rootClassLoader

        val urls = kaptClasspath.map { it.toURI().toURL() }.toTypedArray()
        if (!classfileApt) return URLClassLoader(urls, classLoaderWithToolsJar)
        // The model over classfiles reads them with the ASM embedded in KGP.
        return object : URLClassLoader(urls, classLoaderWithToolsJar) {
            override fun findClass(name: String): Class<*> =
                if (name.startsWith("org.jetbrains.org.objectweb.asm.")) KaptExecution::class.java.classLoader.loadClass(name)
                else super.findClass(name)
        }
    }

    private fun javacIsAlreadyHere(): Boolean {
        return try {
            Class.forName(JAVAC_CONTEXT_CLASS, false, KaptExecution::class.java.classLoader) != null
        } catch (e: Throwable) {
            false
        }
    }

    private fun createKaptOptions(
        classLoader: ClassLoader,
        executionToken: KaptExecutionToken,
        classLoadersCacheForExecution: ClassLoadersCache?,
    ): Any = with(optionsForWorker) {
        val flags = classLoader.kaptClass("Kapt").declaredMethods.single { it.name == "kaptFlags" }.invoke(null, flags)

        val mode = classLoader.kaptClass("AptMode")
            .enumConstants.single { (it as Enum<*>).name == "APT_ONLY" }

        val detectMemoryLeaksMode = classLoader.kaptClass("DetectMemoryLeaksMode")
            .enumConstants.single { (it as Enum<*>).name == detectMemoryLeaks }

        val stubGenerationSchemeEnum = classLoader.kaptClass("StubGenerationScheme")
            .enumConstants.single { (it as Enum<*>).name == stubGenerationScheme.uppercase() }

        //in case cache was enabled and then disabled
        //or disabled for some modules
        val cacheableProcessorClasspath = processingExternalClasspath
        val cacheableProcessorClasspathSet = cacheableProcessorClasspath.toSet()
        val processingClassLoader =
            if (classloadersCacheSize > 0) {
                checkNotNull(classLoadersCacheForExecution) {
                    "KAPT classloaders cache must be initialized when classloaders cache size is positive"
                }.getForProcessorClasspath(
                    executionToken = executionToken,
                    executionLocalProcessorClasspath = processingClasspath - cacheableProcessorClasspathSet,
                    cacheableProcessorClasspath = cacheableProcessorClasspath,
                )
            } else {
                null
            }

        classLoader.kaptClass("KaptOptions").constructors.single().newInstance(
            projectBaseDir,
            compileClasspath,
            javaSourceRoots,

            changedFiles,
            compiledSources,
            incAptCache,
            classpathChanges,

            sourcesOutputDir,
            classesOutputDir,
            stubsOutputDir,
            classfileAptClassesDir ?: stubsOutputDir, // sic! (the stub task's classfiles with annotation processing over classfiles)

            processingClasspath,
            processors,

            processingOptions,
            javacOptions,

            flags,
            mode,
            detectMemoryLeaksMode,
            stubGenerationSchemeEnum,
            /*stubWriterThreads=*/1, // this task only runs annotation processing, the stubs are written by kaptGenerateStubs

            processingClassLoader,
            disableClassloaderCacheForProcessors,
            /*processorsPerfReportFile=*/null,
            /*fileReadHistoryReportFile*/null,
        )
    }

    private fun findRootClassLoader(): ClassLoader = KaptExecution::class.java.classLoader.rootOrSelf()
}

// Distinguishes one KAPT execution from another so execution-local classloaders are released at the
// correct execution boundary. Otherwise, the daemon can keep the project's own jars open and, on
// Windows, prevent the project directory from being deleted.
internal class KaptExecutionToken internal constructor() {
    internal var closed: Boolean = false
}

internal data class KaptOptionsForWorker(
    val projectBaseDir: File,
    val compileClasspath: List<File>,
    val javaSourceRoots: List<File>,

    val changedFiles: List<File>,
    val compiledSources: List<File>,
    val incAptCache: File?,
    val classpathChanges: List<String>,

    val sourcesOutputDir: File,
    val classesOutputDir: File,
    val stubsOutputDir: File,

    val processingClasspath: List<File>,
    val processingExternalClasspath: List<File>,
    val processors: List<String>,

    val processingOptions: Map<String, String>,
    val javacOptions: Map<String, String>,

    val flags: Set<String>,
    val stubGenerationScheme: String,
    val detectMemoryLeaks: String,

    val disableClassloaderCacheForProcessors: Set<String>,

    /** With `kapt.classfile.apt`: the stub task's classfiles. */
    val classfileAptClassesDir: File?,
) : Serializable

internal enum class KaptDetectMemoryLeaksMode {
    STANDARD, PARANOID, NONE;

    companion object {
        fun fromExtensionValue(value: String): KaptDetectMemoryLeaksMode = when (value) {
            "default", "standard" -> STANDARD
            "paranoid" -> PARANOID
            "none" -> NONE
            else -> throw IllegalArgumentException(
                "Unknown kapt 'detectMemoryLeaks' value '$value', expected one of: 'standard', 'paranoid', 'none'."
            )
        }
    }
}

/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner

import org.gradle.api.Project
import org.gradle.api.invocation.Gradle
import org.gradle.api.logging.Logger
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.jvm.tasks.Jar
import org.gradle.workers.WorkQueue
import org.gradle.workers.WorkerExecutor
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.cli.common.arguments.*
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments as BtaCommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments as BtaCommonToolArguments
import org.jetbrains.kotlin.compilerRunner.btapi.BtaToolchain
import org.jetbrains.kotlin.compilerRunner.btapi.KgpCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpCommonToolArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpJvmCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.BuildSessionService
import org.jetbrains.kotlin.compilerRunner.btapi.GradleBuildToolsApiCompilerRunner
import org.jetbrains.kotlin.daemon.client.CompileServiceSession
import org.jetbrains.kotlin.daemon.common.CompilerId
import org.jetbrains.kotlin.daemon.common.configureDaemonJVMOptions
import org.jetbrains.kotlin.daemon.common.filterExtractProps
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtensionOrNull
import org.jetbrains.kotlin.gradle.internal.ClassLoadersCachingBuildService
import org.jetbrains.kotlin.gradle.logging.kotlinDebug
import org.jetbrains.kotlin.gradle.logging.kotlinInfo
import org.jetbrains.kotlin.gradle.plugin.BuildFinishedListenerService
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.plugin.internal.BuildIdService
import org.jetbrains.kotlin.gradle.plugin.internal.state.TaskLoggers
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinWithJavaTarget
import org.jetbrains.kotlin.gradle.plugin.statistics.CompilerArgumentMetrics
import org.jetbrains.kotlin.gradle.plugin.statistics.KotlinCompilerRefIndexMetrics
import org.jetbrains.kotlin.gradle.tasks.*
import org.jetbrains.kotlin.gradle.utils.IsolatedKotlinClasspathClassCastException
import org.jetbrains.kotlin.gradle.utils.defaultKotlinVersion
import org.jetbrains.kotlin.gradle.utils.javaSourceSetsIfAvailable
import org.jetbrains.kotlin.gradle.utils.newTmpFile
import org.jetbrains.kotlin.gradle.utils.parseKotlinVersion
import org.jetbrains.kotlin.incremental.IncrementalModuleEntry
import org.jetbrains.kotlin.incremental.IncrementalModuleInfo
import org.jetbrains.kotlin.statistics.metrics.StatisticsValuesConsumer
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write


const val CREATED_CLIENT_FILE_PREFIX = "Created client-is-alive flag file: "
const val EXISTING_CLIENT_FILE_PREFIX = "Existing client-is-alive flag file: "
const val CREATED_SESSION_FILE_PREFIX = "Created session-is-alive flag file: "
const val EXISTING_SESSION_FILE_PREFIX = "Existing session-is-alive flag file: "
const val DELETED_SESSION_FILE_PREFIX = "Deleted session-is-alive flag file: "
const val COULD_NOT_CONNECT_TO_DAEMON_MESSAGE = "Could not connect to Kotlin compile daemon"

/** The command-line form of [BtaCommonToolArguments.VERSION]. */
private const val VERSION_ARGUMENT = "-version"

/**
 * Removes [BtaCommonToolArguments.VERSION] from these arguments, both the typed value and the command-line arguments.
 *
 * @return whether the compiler version was present in the compiler arguments
 */
internal fun KgpCommonToolArgumentsBuilder.removeVersionArgument(): Boolean {
    var isVersionRequested = getOrDefault(BtaCommonToolArguments.VERSION, false)
    if (isSet(BtaCommonToolArguments.VERSION)) {
        this[BtaCommonToolArguments.VERSION] = false
    }
    val otherCommandLineArguments = commandLineArguments.filter { argument ->
        val isVersionArgument = argument.substringBefore('=') == VERSION_ARGUMENT
        if (isVersionArgument) {
            isVersionRequested = argument.substringAfter('=', missingDelimiterValue = "true") != "false"
        }
        !isVersionArgument
    }
    replaceCommandLineArguments(otherCommandLineArguments)
    return isVersionRequested
}

internal fun createGradleCompilerRunner(
    taskProvider: GradleCompileTaskProvider,
    toolsJar: File?,
    compilerExecutionSettings: CompilerExecutionSettings,
    buildMetricsReporter: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    workerExecutor: WorkerExecutor,
    runViaBuildToolsApi: Boolean,
    cachedClassLoadersService: Property<ClassLoadersCachingBuildService>,
    buildFinishedListenerService: Provider<BuildFinishedListenerService>,
    buildIdService: Provider<BuildIdService>,
    buildSessionService: Provider<BuildSessionService>,
    fusMetricsConsumer: Provider<StatisticsValuesConsumer>,
    diagnosticsReporter: UsesKotlinToolingDiagnostics,
): GradleCompilerRunner {
    if (runViaBuildToolsApi) {
        return GradleBuildToolsApiCompilerRunner(
            taskProvider,
            toolsJar,
            compilerExecutionSettings,
            buildMetricsReporter,
            workerExecutor,
            cachedClassLoadersService,
            buildFinishedListenerService,
            buildIdService,
            buildSessionService,
            fusMetricsConsumer,
        )
    } else if (compilerExecutionSettings.generateCompilerRefIndex) {
        diagnosticsReporter.reportDiagnostic(
            KotlinToolingDiagnostics.GeneratingCompilerRefIndexWithoutBuildToolsApi(
                taskProvider.projectName.get(),
                taskProvider.projectPath.get(),
            )
        )
    }
    return GradleCompilerRunnerWithWorkers(
        taskProvider,
        toolsJar,
        compilerExecutionSettings,
        buildMetricsReporter,
        workerExecutor,
        fusMetricsConsumer
    )
}

/*
Using real taskProvider cause "field 'taskProvider' from type 'org.jetbrains.kotlin.compilerRunner.GradleCompilerRunner':
value 'fixed(class org.jetbrains.kotlin.gradle.tasks.KotlinCompile_Decorated, task ':compileKotlin')'
is not assignable to 'org.gradle.api.tasks.TaskProvider'" exception
 */
internal open class GradleCompilerRunner(
    protected val taskProvider: GradleCompileTaskProvider,
    protected val jdkToolsJar: File?,
    protected val compilerExecutionSettings: CompilerExecutionSettings,
    protected val buildMetrics: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    protected val fusMetricsConsumer: Provider<StatisticsValuesConsumer>,
) {

    internal val pathProvider = taskProvider.path.get()
    internal val loggerProvider = taskProvider.logger.get()
    internal val buildDirProvider = taskProvider.buildDir.get().asFile
    internal val projectDirProvider = taskProvider.projectDir.get()
    internal val sessionDirProvider = taskProvider.sessionsDir.get()
    internal val rootProjectNameProvider = taskProvider.rootProjectName.get()
    internal val incrementalModuleInfoProvider = taskProvider.buildModulesInfo
    internal val errorsFiles = taskProvider.errorsFiles.get()

    /**
     * Compiler might be executed asynchronously. Do not do anything requiring end of compilation after this function is called.
     * @see [GradleKotlinCompilerWork]
     */
    fun runJvmCompilerAsync(
        arguments: KgpJvmCompilationArguments,
        environment: GradleCompilerEnvironment,
        jdkHome: File,
        taskOutputsBackup: TaskOutputsBackup?,
    ): WorkQueue? {
        val compilerArguments = arguments.compilerArguments
        if (compilerArguments.getOrDefault(JvmCompilerArguments.JDK_HOME, null) == null &&
            !compilerArguments.getOrDefault(JvmCompilerArguments.NO_JDK, false)
        ) {
            compilerArguments[JvmCompilerArguments.JDK_HOME] = jdkHome.absoluteFile.toPath()
        }
        val jdkHomeArgument = compilerArguments.getOrDefault(JvmCompilerArguments.JDK_HOME, null)
        loggerProvider.kotlinInfo("Kotlin compilation 'jdkHome' argument: $jdkHomeArgument")
        // As for other platforms, KGP logs the compiler version instead of the compiler
        if (compilerArguments.removeVersionArgument()) {
            logCompilerVersion(environment)
        }

        if (fusMetricsConsumer.isPresent) {
            collectCompilerArgumentMetrics(arguments.toCompilerArguments())
        }
        val workArgs = createWorkArguments(
            compilerClassName = KotlinCompilerClass.JVM,
            // The compiler gets the arguments via `btaCompilationArguments`
            compilerArgs = emptyArray(),
            environment = environment,
            isVerbose = compilerArguments.getOrDefault(BtaCommonToolArguments.VERBOSE, false),
            allWarningsAsErrors = compilerArguments.getOrDefault(BtaCommonToolArguments.WERROR, false),
            languageVersion = compilerArguments.getOrDefault(BtaCommonCompilerArguments.LANGUAGE_VERSION, null)?.stringValue,
            btaToolchain = BtaToolchain.JVM,
            btaCompilationArguments = arguments,
        )
        return runCompilerAsync(workArgs, environment, taskOutputsBackup)
    }

    /**
     * Compiler might be executed asynchronously. Do not do anything requiring end of compilation after this function is called.
     * @see [GradleKotlinCompilerWork]
     */
    fun runJsCompilerAsync(
        args: K2JSCompilerArguments,
        environment: GradleCompilerEnvironment,
        taskOutputsBackup: TaskOutputsBackup?,
    ): WorkQueue? {
        return runCompilerAsync(KotlinCompilerClass.JS, args, environment, taskOutputsBackup)
    }

    /**
     * Compiler might be executed asynchronously. Do not do anything requiring end of compilation after this function is called.
     * @see [GradleKotlinCompilerWork]
     */
    fun runWasmCompilerAsync(
        args: KotlinWasmCompilerArguments,
        environment: GradleCompilerEnvironment,
        taskOutputsBackup: TaskOutputsBackup?,
    ): WorkQueue? {
        return runCompilerAsync(KotlinCompilerClass.WASM, args, environment, taskOutputsBackup)
    }

    /**
     * Compiler might be executed asynchronously. Do not do anything requiring end of compilation after this function is called.
     * @see [GradleKotlinCompilerWork]
     */
    fun runMetadataCompilerAsync(
        args: K2MetadataCompilerArguments,
        environment: GradleCompilerEnvironment,
    ): WorkQueue? {
        return runCompilerAsync(KotlinCompilerClass.METADATA, args, environment)
    }

    /**
     * Compiler might be executed asynchronously. Do not do anything requiring end of compilation after this function is called.
     *
     * Supported only via the Build Tools API.
     */
    fun runNativeCompilerAsync(
        args: K2NativeCompilerArguments,
        environment: GradleCompilerEnvironment,
    ): WorkQueue? {
        return runCompilerAsync(KotlinCompilerClass.NATIVE, args, environment)
    }

    private fun runCompilerAsync(
        compilerClassName: String,
        compilerArgs: CommonCompilerArguments,
        environment: GradleCompilerEnvironment,
        taskOutputsBackup: TaskOutputsBackup? = null,
    ): WorkQueue? {
        if (compilerArgs.version) {
            logCompilerVersion(environment)
            compilerArgs.version = false
        }
        // adds -- to separate free args from other args to survive KGP's parsing back until reaching BTA
        val argsArray = compilerArgs.toArgumentStrings(false, addFreeArgsDelimiter = this is GradleBuildToolsApiCompilerRunner).toTypedArray()

        collectCompilerArgumentMetrics(compilerArgs)

        val workArgs = createWorkArguments(
            compilerClassName = compilerClassName,
            compilerArgs = argsArray,
            environment = environment,
            isVerbose = compilerArgs.verbose,
            allWarningsAsErrors = compilerArgs.allWarningsAsErrors,
            languageVersion = compilerArgs.languageVersion,
            btaToolchain = toBtaToolchain(compilerClassName, compilerArgs),
            btaCompilationArguments = null,
        )
        return runCompilerAsync(workArgs, environment, taskOutputsBackup)
    }

    private fun logCompilerVersion(environment: GradleCompilerEnvironment) {
        loggerProvider.lifecycle(
            "Kotlin version " + loadCompilerVersion(environment.compilerClasspath) +
                    " (JRE " + System.getProperty("java.runtime.version") + ")"
        )
    }

    private fun collectCompilerArgumentMetrics(compilerArgs: CommonCompilerArguments) {
        fusMetricsConsumer.orNull?.let { metricsConsumer ->
            CompilerArgumentMetrics.collectMetrics(
                compilerArgs,
                // -- delimeter is needed for BTA, but not needed for arguments reparsing
                compilerArgs.toArgumentStrings(addFreeArgsDelimiter = false).toTypedArray(),
                loggerProvider,
                metricsConsumer,
            )
            KotlinCompilerRefIndexMetrics.collectMetrics(compilerExecutionSettings.generateCompilerRefIndex, metricsConsumer)
        }
    }

    private fun createWorkArguments(
        compilerClassName: String,
        compilerArgs: Array<String>,
        environment: GradleCompilerEnvironment,
        isVerbose: Boolean,
        allWarningsAsErrors: Boolean,
        languageVersion: String?,
        btaToolchain: BtaToolchain?,
        btaCompilationArguments: KgpCompilationArguments?,
    ): GradleKotlinCompilerWorkArguments {
        val incrementalCompilationEnvironment = environment.incrementalCompilationEnvironment
        val modulesInfo = incrementalCompilationEnvironment?.let { incrementalModuleInfoProvider.orNull?.info }
        return GradleKotlinCompilerWorkArguments(
            projectFiles = ProjectFilesForCompilation(
                loggerProvider,
                projectDirProvider,
                buildDirProvider,
                rootProjectNameProvider,
                sessionDirProvider
            ),
            compilerFullClasspath = environment.compilerFullClasspath(jdkToolsJar),
            compilerClassName = compilerClassName,
            compilerArgs = compilerArgs,
            isVerbose = isVerbose,
            incrementalCompilationEnvironment = incrementalCompilationEnvironment,
            incrementalModuleInfo = modulesInfo,
            outputFiles = environment.outputFiles.toList(),
            taskPath = pathProvider,
            reportingSettings = environment.reportingSettings,
            icEventReport = environment.icEventReport,
            kotlinScriptExtensions = environment.kotlinScriptExtensions,
            allWarningsAsErrors = allWarningsAsErrors,
            compilerExecutionSettings = compilerExecutionSettings,
            errorsFiles = errorsFiles,
            kotlinPluginVersion = getKotlinPluginVersion(loggerProvider),
            //no need to log warnings in MessageCollector hear it will be logged by compiler
            kotlinLanguageVersion = languageVersion?.let(::parseKotlinVersion) ?: defaultKotlinVersion,
            compilerArgumentsLogLevel = environment.compilerArgumentsLogLevel,
            btaToolchain = btaToolchain,
            btaCompilationArguments = btaCompilationArguments,
        )
    }

    private fun runCompilerAsync(
        workArgs: GradleKotlinCompilerWorkArguments,
        environment: GradleCompilerEnvironment,
        taskOutputsBackup: TaskOutputsBackup?,
    ): WorkQueue? {
        TaskLoggers.put(pathProvider, loggerProvider)
        return runCompilerAsync(
            workArgs,
            taskOutputsBackup,
            diagnostics = environment,
        )
    }

    private fun toBtaToolchain(
        compilerClassName: String,
        compilerArgs: CommonCompilerArguments,
    ): BtaToolchain? = when (compilerClassName) {
        KotlinCompilerClass.JVM -> BtaToolchain.JVM
        KotlinCompilerClass.JS -> {
            if ((compilerArgs as K2JSCompilerArguments).includes == null) BtaToolchain.JS_COMPILATION
            else BtaToolchain.JS_LINKING
        }
        KotlinCompilerClass.WASM -> {
            if ((compilerArgs as KotlinWasmCompilerArguments).includes == null) BtaToolchain.WASM_COMPILATION
            else BtaToolchain.WASM_LINKING
        }
        KotlinCompilerClass.METADATA -> BtaToolchain.METADATA
        KotlinCompilerClass.NATIVE -> BtaToolchain.NATIVE_COMPILATION
        else -> null
    }

    protected open fun runCompilerAsync(
        workArgs: GradleKotlinCompilerWorkArguments,
        taskOutputsBackup: TaskOutputsBackup?,
        diagnostics: UsesKotlinToolingDiagnosticsParameters,
    ): WorkQueue? {
        try {
            buildMetrics.addTimeMetric(CALL_WORKER)
            val kotlinCompilerRunnable = GradleKotlinCompilerWork(workArgs, diagnostics)
            kotlinCompilerRunnable.run()
        } catch (e: FailedCompilationException) {
            // Restore outputs only for CompilationErrorException or OOMErrorException (see GradleKotlinCompilerWorkAction.execute)
            taskOutputsBackup?.tryRestoringOnRecoverableException(e) { restoreAction ->
                buildMetrics.measure(RESTORE_OUTPUT_FROM_BACKUP) {
                    restoreAction()
                }
            }
            throw e
        }

        return null
    }

    companion object {
        @Synchronized
        internal fun getDaemonConnectionImpl(
            clientIsAliveFlagFile: File,
            sessionIsAliveFlagFile: File,
            compilerFullClasspath: List<File>,
            messageCollector: MessageCollector,
            daemonJvmArgs: List<String>?,
            isDebugEnabled: Boolean,
        ): CompileServiceSession? {
            val compilerId = CompilerId.makeCompilerId(compilerFullClasspath)
            val daemonJvmOptions = configureDaemonJVMOptions(
                inheritMemoryLimits = true,
                inheritOtherJvmOptions = false,
                inheritAdditionalProperties = true
            ).also { opts ->
                if (!daemonJvmArgs.isNullOrEmpty()) {
                    opts.jvmParams.addAll(
                        daemonJvmArgs.filterExtractProps(opts.mappers, "", opts.restMapper)
                    )
                }
            }

            return KotlinCompilerRunnerUtils.newDaemonConnection(
                compilerId, clientIsAliveFlagFile, sessionIsAliveFlagFile,
                messageCollector = messageCollector,
                isDebugEnabled = isDebugEnabled,
                daemonJVMOptions = daemonJvmOptions
            )
        }

        @Volatile
        private var cachedGradle = WeakReference<Gradle>(null)

        @Volatile
        private var cachedModulesInfo: IncrementalModuleInfo? = null

        // Note: this function is not compatible with Isolated Projects KT-80262
        @Synchronized
        internal fun buildModulesInfo(gradle: Gradle): IncrementalModuleInfo {
            if (cachedGradle.get() === gradle && cachedModulesInfo != null) return cachedModulesInfo!!

            val dirToModule = HashMap<File, IncrementalModuleEntry>()
            val nameToModules = HashMap<String, HashSet<IncrementalModuleEntry>>()
            val jarToClassListFile = HashMap<File, File>()
            val jarToModule = HashMap<File, IncrementalModuleEntry>()

            val multiplatformProjectTasks = mutableMapOf<Project, MutableSet<String>>()

            gradle.taskGraph.allTasks.forEach { task ->
                val project = task.project

                /*
                Ignoring isolated classpath:
                An inaccessible project is not a fatal issue here. Missing information will "only" lead to non-incremental
                compilation. We expect the user to be warned about this misconfiguration during configuration phase.
                 */
                val multiplatformExtension = try {
                    project.multiplatformExtensionOrNull
                } catch (_: IsolatedKotlinClasspathClassCastException) {
                    null
                }

                if (multiplatformExtension != null) {
                    // Just record this, we'll process them later
                    val tasksInProject = multiplatformProjectTasks[project] ?: mutableSetOf()
                    tasksInProject.add(task.name)
                    multiplatformProjectTasks[project] = tasksInProject
                }

                if (task is AbstractKotlinCompile<*>) {
                    val module = IncrementalModuleEntry(
                        project.path,
                        task.taskModuleName,
                        project.layout.buildDirectory.get().asFile,
                        task.buildHistoryFile.get().asFile,
                    )
                    dirToModule[task.destinationDirectory.get().asFile] = module
                    task.javaOutputDir.orNull?.asFile?.let { dirToModule[it] = module }
                    nameToModules.getOrPut(module.name) { HashSet() }.add(module)

                    if (task is Kotlin2JsCompile) {
                        (jarForJavaSourceSet(project, task.sourceSetName.get()))?.let {
                            jarToModule[it] = module
                        }
                    }
                }
            }

            for ((project, tasksInProject) in multiplatformProjectTasks) {
                project.extensions.findByType(KotlinMultiplatformExtension::class.java)?.let { kotlinExt ->
                    for (target in kotlinExt.targets) {
                        val mainCompilation = target.compilations.findByName(KotlinCompilation.MAIN_COMPILATION_NAME) ?: continue

                        if (mainCompilation.compileKotlinTaskName !in tasksInProject || target.artifactsTaskName !in tasksInProject) {
                            // tasks are not part of the task graph, skip
                            continue
                        }

                        val kotlinTask = mainCompilation.compileTaskProvider.get() as? AbstractKotlinCompile<*> ?: continue
                        val module = IncrementalModuleEntry(
                            project.path,
                            kotlinTask.taskModuleName,
                            project.layout.buildDirectory.get().asFile,
                            kotlinTask.buildHistoryFile.get().asFile,
                        )
                        val jarTask = project.tasks.findByName(target.artifactsTaskName) as? AbstractArchiveTask ?: continue
                        jarToModule[jarTask.archiveFile.get().asFile.normalize().absoluteFile] = module
                        if (target is KotlinWithJavaTarget<*, *>) {
                            val jar = project.tasks.getByName(target.artifactsTaskName) as Jar
                            jarToClassListFile[jar.archiveFile.get().asFile.normalize().absoluteFile] =
                                target.defaultArtifactClassesListFile.get()
                        }

                    }
                }
            }

            return IncrementalModuleInfo(
                rootProjectBuildDir = gradle.rootProject.layout.buildDirectory.get().asFile,
                dirToModule = dirToModule,
                nameToModules = nameToModules,
                jarToClassListFile = jarToClassListFile,
                jarToModule = jarToModule,
            ).also {
                cachedGradle = WeakReference(gradle)
                cachedModulesInfo = it
            }
        }

        private val AbstractKotlinCompile<*>.taskModuleName
            get() = when (this) {
                is KotlinCompile -> compilerOptions.moduleName.get()
                is Kotlin2JsCompile -> compilerOptions.moduleName.get()
                is KotlinCompileCommon -> {
                    @Suppress("DEPRECATION")
                    moduleName.get()
                }
                else -> throw IllegalStateException("Unknown AbstractKotlinCompile task instance: ${this::class.qualifiedName}")
            }

        private fun jarForJavaSourceSet(
            project: Project,
            sourceSetName: String,
        ): File? {
            val sourceSets = project.javaSourceSetsIfAvailable ?: return null
            val sourceSet = sourceSets.findByName(sourceSetName) ?: return null

            val jarTask = project.tasks.findByName(sourceSet.jarTaskName) as? Jar
            return jarTask?.archiveFile?.get()?.asFile
        }

        @Synchronized
        internal fun clearBuildModulesInfo() {
            cachedGradle = WeakReference<Gradle>(null)
            cachedModulesInfo = null
        }

        // created once per gradle instance
        // when gradle daemon dies, kotlin daemon should die too
        // however kotlin daemon (if it idles enough) can die before gradle daemon dies
        @Volatile
        private var clientIsAliveFlagFile: File? = null

        @Synchronized
        internal fun getOrCreateClientFlagFile(log: Logger, projectName: String): File {
            if (clientIsAliveFlagFile == null || !clientIsAliveFlagFile!!.exists()) {
                clientIsAliveFlagFile = newTmpFile(prefix = "kotlin-compiler-in-${projectName}-", suffix = ".alive")
                log.kotlinDebug { CREATED_CLIENT_FILE_PREFIX + clientIsAliveFlagFile!!.normalize().absoluteFile }
            } else {
                log.kotlinDebug { EXISTING_CLIENT_FILE_PREFIX + clientIsAliveFlagFile!!.normalize().absoluteFile }
            }

            return clientIsAliveFlagFile!!
        }

        internal fun String.normalizeForFlagFile(): String {
            val validChars = ('a'..'z') + ('0'..'9') + "-_"
            return filter { it in validChars }
        }

        // session is created per build
        private var sessionFlagFile: File? = null

        private val sessionFileLock = ReentrantReadWriteLock(true)

        // session files are deleted at org.jetbrains.kotlin.gradle.plugin.KotlinGradleBuildServices.buildFinished

        internal fun getOrCreateSessionFlagFile(
            log: Logger,
            sessionsDir: File,
        ): File {
            sessionFileLock.read {
                val sessionFlagRead = sessionFlagFile
                if (sessionFlagRead != null && sessionFlagRead.exists()) {
                    return sessionFlagRead.sessionFileFlagExists(log)
                }
            }

            sessionFileLock.write {
                val sessionFlagWrite = sessionFlagFile
                if (sessionFlagWrite != null && sessionFlagWrite.exists()) {
                    return sessionFlagWrite.sessionFileFlagExists(log)
                }

                return newTmpFile(
                    prefix = "kotlin-compiler-",
                    suffix = ".salive",
                    directory = sessionsDir.apply { mkdirs() })
                    .also {
                        sessionFlagFile = it
                        log.kotlinDebug { CREATED_SESSION_FILE_PREFIX + it.absolutePath }
                    }
            }
        }

        private fun File.sessionFileFlagExists(log: Logger): File {
            log.kotlinDebug { EXISTING_SESSION_FILE_PREFIX + absolutePath }
            return this
        }
    }
}

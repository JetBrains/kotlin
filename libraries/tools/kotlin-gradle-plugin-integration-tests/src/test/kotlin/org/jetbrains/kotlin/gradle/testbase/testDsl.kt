/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.api.Project
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.gradle.kotlin.dsl.support.serviceOf
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.internal.DefaultGradleRunner
import org.gradle.tooling.BuildAction
import org.gradle.tooling.GradleConnector
import org.gradle.tooling.ProjectConnection
import org.gradle.tooling.events.ProgressEvent
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.provider.model.ToolingModelBuilder
import org.gradle.tooling.provider.model.ToolingModelBuilderRegistry
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.cli.common.CompilerSystemProperties
import org.jetbrains.kotlin.cli.common.isWindows
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.util.isTeamCityRun
import org.jetbrains.kotlin.gradle.util.runProcess
import org.jetbrains.kotlin.gradle.utils.normalizedAbsolutePath
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.presetName
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.utils.addToStdlib.applyIf
import org.jetbrains.kotlin.utils.addToStdlib.ifTrue
import org.junit.jupiter.api.Assumptions
import java.io.File
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.management.ManagementFactory
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val defaultGradleDaemonMemoryLimitInMb = 2048
private const val defaultKotlinDaemonMemoryLimitInMb = 512

/**
 * Create a new test project.
 *
 * @param [projectName] test project name in `src/test/resources/testProject` directory.
 * @param [buildOptions] common Gradle build options
 * @param [buildJdk] path to JDK build should run with. *Note* Only append to 'gradle.properties'!
 * @param [enableKotlinDaemonMemoryLimitInMb] limit max heap size for Kotlin Daemon.
 * `null` enables the default limit inherited from the Gradle process.
 * @param [kotlinDaemonIdleTimeout] idle timeout after which the Kotlin Daemon shuts down.
 * `null` leaves the timeout unconfigured.
 */
@OptIn(EnvironmentalVariablesOverride::class)
fun KGPBaseTest.project(
    projectName: String,
    gradleVersion: GradleVersion,
    buildOptions: BuildOptions = defaultBuildOptions,
    enableBuildScan: Boolean = false,
    enableOfflineMode: Boolean = false,
    addHeapDumpOptions: Boolean = true,
    enableGradleDebug: EnableGradleDebug = EnableGradleDebug.AUTO,
    enableGradleDaemonMemoryLimitInMb: Int? = defaultGradleDaemonMemoryLimitInMb,
    enableKotlinDaemonMemoryLimitInMb: Int? = defaultKotlinDaemonMemoryLimitInMb,
    kotlinDaemonIdleTimeout: Duration? = 1.minutes,
    projectPathAdditionalSuffix: String = "",
    buildJdk: File? = null,
    localRepoDir: Path? = defaultLocalRepo(gradleVersion),
    environmentVariables: EnvironmentalVariables = EnvironmentalVariables(),
    dependencyManagement: DependencyManagement = DependencyManagement.DefaultDependencyManagement(),
    compilerVersion: String? = null,
    test: TestProject.() -> Unit = {},
): TestProject {
    val projectPath = setupProjectFromTestResources(
        projectName,
        gradleVersion,
        workingDir,
        projectPathAdditionalSuffix,
    )
    projectPath.addDefaultSettingsToSettingsGradle(
        dependencyManagement,
        useLocalRepository = localRepoDir != null,
        compilerVersion,
    )
    projectPath.enableCacheRedirector()
    projectPath.enableAndroidSdk()
    if (buildOptions.languageVersion != null || buildOptions.languageApiVersion != null) {
        projectPath.applyKotlinCompilerArgsPlugin()
    }

    val gradleRunner = GradleRunner
        .create()
        .withProjectDir(projectPath.toFile())
        .withTestKitDir(testKitDir.toAbsolutePath().toFile())
        .withGradleDistribution(gradleDistributionUri(gradleVersion))

    val testProject = TestProject(
        gradleRunner = gradleRunner,
        projectName = projectName,
        projectPath = projectPath,
        buildOptions = buildOptions,
        gradleVersion = gradleVersion,
        enableBuildScan = enableBuildScan,
        enableOfflineMode = enableOfflineMode,
        enableGradleDebug = enableGradleDebug,
        enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
        enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
        kotlinDaemonIdleTimeout = kotlinDaemonIdleTimeout,
        addHeapDumpOptions = addHeapDumpOptions,
        environmentVariables = environmentVariables,
        counter = KGPBaseTest.counter.get(),
    )
    addHeapDumpOptions.ifTrue { testProject.addHeapDumpOptions() }
    localRepoDir?.let { testProject.useLocalRepository(localRepoDir) }
    if (buildJdk != null) testProject.setupNonDefaultJdk(buildJdk)

    val result = runCatching {
        testProject.test()
    }
    // A convenient place to place a breakpoint to be able to inspect project output files
    result.getOrThrow()
    return testProject
}

private fun gradleDistributionUri(gradleVersion: GradleVersion) =
    URI("https://cache-redirector.jetbrains.com/services.gradle.org/distributions/gradle-${gradleVersion.version}-bin.zip")

/**
 * Create a new test project with configuring single native target.
 *
 * @param [projectName] test project name in `src/test/resources/testProject` directory.
 * @param [buildOptions] common Gradle build options
 * @param [buildJdk] path to JDK build should run with. *Note* Only append to 'gradle.properties'!
 * @param [enableKotlinDaemonMemoryLimitInMb] limit max heap size for Kotlin Daemon.
 * `null` enables the default limit inherited from the Gradle process.
 */
@OptIn(EnvironmentalVariablesOverride::class)
fun KGPBaseTest.nativeProject(
    projectName: String,
    gradleVersion: GradleVersion,
    buildOptions: BuildOptions = defaultBuildOptions,
    enableBuildScan: Boolean = false,
    enableOfflineMode: Boolean = false,
    dependencyManagement: DependencyManagement = DependencyManagement.DefaultDependencyManagement(),
    addHeapDumpOptions: Boolean = true,
    enableGradleDebug: EnableGradleDebug = EnableGradleDebug.AUTO,
    enableGradleDaemonMemoryLimitInMb: Int? = defaultGradleDaemonMemoryLimitInMb,
    enableKotlinDaemonMemoryLimitInMb: Int? = defaultKotlinDaemonMemoryLimitInMb,
    kotlinDaemonIdleTimeout: Duration? = 1.minutes,
    projectPathAdditionalSuffix: String = "",
    buildJdk: File? = null,
    localRepoDir: Path? = null,
    environmentVariables: EnvironmentalVariables = EnvironmentalVariables(),
    configureSubProjects: Boolean = false,
    test: TestProject.() -> Unit = {},
): TestProject {
    val project = project(
        projectName = projectName,
        gradleVersion = gradleVersion,
        buildOptions = buildOptions,
        enableBuildScan = enableBuildScan,
        enableOfflineMode = enableOfflineMode,
        dependencyManagement = dependencyManagement,
        addHeapDumpOptions = addHeapDumpOptions,
        enableGradleDebug = enableGradleDebug,
        enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
        enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
        kotlinDaemonIdleTimeout = kotlinDaemonIdleTimeout,
        projectPathAdditionalSuffix = projectPathAdditionalSuffix,
        buildJdk = buildJdk,
        localRepoDir = localRepoDir,
        environmentVariables = environmentVariables,
    )
    project.configureSingleNativeTarget(configureSubProjects)
    project.test()
    return project
}

/**
 * Trigger test project build with given [buildArguments] and assert build is successful.
 */
fun TestProject.build(
    vararg buildArguments: String,
    enableGradleDebug: EnableGradleDebug = this.enableGradleDebug,
    kotlinDaemonDebugPort: Int? = this.kotlinDaemonDebugPort,
    enableBuildCacheDebug: Boolean = false,
    enableBuildScan: Boolean = this.enableBuildScan,
    enableOfflineMode: Boolean = this.enableOfflineMode,
    enableGradleDaemonMemoryLimitInMb: Int? = this.enableGradleDaemonMemoryLimitInMb,
    enableKotlinDaemonMemoryLimitInMb: Int? = this.enableKotlinDaemonMemoryLimitInMb,
    buildOptions: BuildOptions = this.buildOptions,
    environmentVariables: EnvironmentalVariables = this.environmentVariables,
    inputStream: InputStream? = null,
    forwardBuildOutput: Boolean = enableGradleDebug.toBooleanFlag(),
    gradleRunnerAction: GradleRunner.() -> BuildResult = GradleRunner::build,
    assertions: BuildResult.() -> Unit = {},
) = buildWithAction(
    parameters = BuildParameterization(
        buildArguments = buildArguments.toList(),
        enableGradleDebug = enableGradleDebug,
        kotlinDaemonDebugPort = kotlinDaemonDebugPort,
        enableBuildCacheDebug = enableBuildCacheDebug,
        enableBuildScan = enableBuildScan,
        enableOfflineMode = enableOfflineMode,
        buildOptions = buildOptions,
        enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
        enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
        environmentVariables = environmentVariables,
        forwardBuildOutput = forwardBuildOutput,
    ),
    assertions = assertions,
    inputStream = inputStream,
    action = gradleRunnerAction,
)

/**
 * Trigger test project build with given [buildArguments] and assert build is failed.
 */
fun TestProject.buildAndFail(
    vararg buildArguments: String,
    enableGradleDebug: EnableGradleDebug = this.enableGradleDebug,
    kotlinDaemonDebugPort: Int? = this.kotlinDaemonDebugPort,
    enableBuildCacheDebug: Boolean = false,
    enableBuildScan: Boolean = this.enableBuildScan,
    enableOfflineMode: Boolean = this.enableOfflineMode,
    buildOptions: BuildOptions = this.buildOptions,
    enableGradleDaemonMemoryLimitInMb: Int? = this.enableGradleDaemonMemoryLimitInMb,
    enableKotlinDaemonMemoryLimitInMb: Int? = this.enableKotlinDaemonMemoryLimitInMb,
    environmentVariables: EnvironmentalVariables = this.environmentVariables,
    inputStream: InputStream? = null,
    forwardBuildOutput: Boolean = enableGradleDebug.toBooleanFlag(),
    assertions: BuildResult.() -> Unit = {},
) = buildWithAction(
    parameters = BuildParameterization(
        buildArguments = buildArguments.toList(),
        enableGradleDebug = enableGradleDebug,
        kotlinDaemonDebugPort = kotlinDaemonDebugPort,
        enableBuildCacheDebug = enableBuildCacheDebug,
        enableBuildScan = enableBuildScan,
        enableOfflineMode = enableOfflineMode,
        buildOptions = buildOptions,
        enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
        enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
        environmentVariables = environmentVariables,
        forwardBuildOutput = forwardBuildOutput,
    ),
    assertions = assertions,
    inputStream = inputStream,
    action = GradleRunner::buildAndFail,
)

private data class BuildParameterization(
    val buildArguments: List<String>,
    val enableGradleDebug: EnableGradleDebug,
    val kotlinDaemonDebugPort: Int?,
    val enableBuildCacheDebug: Boolean,
    val enableBuildScan: Boolean,
    val enableOfflineMode: Boolean,
    val buildOptions: BuildOptions,
    val enableGradleDaemonMemoryLimitInMb: Int?,
    val enableKotlinDaemonMemoryLimitInMb: Int?,
    val environmentVariables: EnvironmentalVariables,
    /** If `true`, enable [GradleRunner.forwardOutput]. */
    val forwardBuildOutput: Boolean = enableGradleDebug.toBooleanFlag(),
)

private fun TestProject.buildWithAction(
    parameters: BuildParameterization,
    inputStream: InputStream?,
    assertions: BuildResult.() -> Unit = {},
    action: GradleRunner.() -> BuildResult = GradleRunner::build,
) {
    with(parameters) {
        if (enableBuildScan) agreeToBuildScanService(gradleVersion)
        ensureKotlinCompilerArgumentsPluginAppliedCorrectly(buildOptions)

        val runWithDebug = enableGradleDebug.toBooleanFlag()
        if (runWithDebug && isTeamCityRun) {
            fail("Please don't set `enableGradleDebug = true` in teamcity run, this can fail build")
        }

        val connectSubprocessVMToDebugger =
            runWithDebug && (environmentVariables.overridingEnvironmentVariablesInstantiationBacktrace != null || buildOptions.continuousBuild == true)
        assertBuildScriptsDoNotReferenceTestTempDirectories()
        assertCacheRedirectorAppliedToSettings()
        writePathReferencesToGradleProperties()
        val allBuildArguments = commonBuildSetup(
            buildArguments = buildArguments + pathReferenceArguments,
            buildOptions = buildOptions,
            enableBuildCacheDebug = enableBuildCacheDebug,
            enableBuildScan = enableBuildScan,
            enableOfflineMode = enableOfflineMode,
            enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
            enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
            kotlinDaemonIdleTimeout = kotlinDaemonIdleTimeout,
            addHeapDumpOptions = addHeapDumpOptions,
            connectSubprocessVMToDebugger = connectSubprocessVMToDebugger,
            gradleVersion = gradleVersion,
            kotlinDaemonDebugPort = kotlinDaemonDebugPort
        )
        val gradleRunnerForBuild = gradleRunner
            .also { if (forwardBuildOutput) it.forwardOutput() }
            .withEnvironment(environmentVariables.resolve())
            .withDebug(runWithDebug && !connectSubprocessVMToDebugger)
            .withArguments(allBuildArguments)

        inputStream?.let {
            (gradleRunnerForBuild as DefaultGradleRunner).withStandardInput(it)
        }

        withBuildSummary(allBuildArguments) {
            val buildResult = if (connectSubprocessVMToDebugger) {
                validateDebuggingSocketIsListeningForTestsWithEnv(
                    runCatching {
                        gradleRunnerForBuild.action()
                    },
                    environmentVariables.overridingEnvironmentVariablesInstantiationBacktrace
                )
            } else {
                gradleRunnerForBuild.action()
            }
            if (enableBuildScan) buildResult.printBuildScanUrl()
            assertions(buildResult)
        }
    }
}

fun getGradleUserHome(): Path {
    return testKitDir.toAbsolutePath().normalize()
}


internal class KotlinTestModelBuilder<T>(
    val name: String,
    val builder: (Project) -> T,
) : ToolingModelBuilder {
    override fun canBuild(modelName: String): Boolean = modelName == name

    override fun buildAll(modelName: String, project: Project): Any? = builder(project)
}

inline fun <reified T> TestProject.buildModel(
    vararg tasks: String,
    enableGradleDebug: EnableGradleDebug = this.enableGradleDebug,
    kotlinDaemonDebugPort: Int? = this.kotlinDaemonDebugPort,
    enableBuildCacheDebug: Boolean = false,
    enableBuildScan: Boolean = this.enableBuildScan,
    enableOfflineMode: Boolean = this.enableOfflineMode,
    enableGradleDaemonMemoryLimitInMb: Int? = this.enableGradleDaemonMemoryLimitInMb,
    enableKotlinDaemonMemoryLimitInMb: Int? = this.enableKotlinDaemonMemoryLimitInMb,
    buildOptions: BuildOptions = this.buildOptions,
    environmentVariables: EnvironmentalVariables = this.environmentVariables,
    noinline progressListener: ((ProgressEvent) -> Unit)? = null,
    noinline builder: (Project) -> T,
) = buildModel(
    tasks = tasks, modelClass = T::class.java, enableGradleDebug, kotlinDaemonDebugPort, enableBuildCacheDebug, enableBuildScan,
    enableOfflineMode, enableGradleDaemonMemoryLimitInMb, enableKotlinDaemonMemoryLimitInMb, buildOptions, environmentVariables,
    progressListener, builder,
)

fun <T> TestProject.buildModel(
    vararg tasks: String,
    modelClass: Class<T>,
    enableGradleDebug: EnableGradleDebug = this.enableGradleDebug,
    kotlinDaemonDebugPort: Int? = this.kotlinDaemonDebugPort,
    enableBuildCacheDebug: Boolean = false,
    enableBuildScan: Boolean = this.enableBuildScan,
    enableOfflineMode: Boolean = this.enableOfflineMode,
    enableGradleDaemonMemoryLimitInMb: Int? = this.enableGradleDaemonMemoryLimitInMb,
    enableKotlinDaemonMemoryLimitInMb: Int? = this.enableKotlinDaemonMemoryLimitInMb,
    buildOptions: BuildOptions = this.buildOptions,
    environmentVariables: EnvironmentalVariables = this.environmentVariables,
    progressListener: ((ProgressEvent) -> Unit)? = null,
    builder: (Project) -> T,
): T {
    Assumptions.assumeFalse(isWindows, "Building model is not working on Windows KT-84353")
    val buildParams = commonBuildSetup(
        buildArguments = pathReferenceArguments, // task names are passed separately for build model
        buildOptions = buildOptions,
        enableBuildCacheDebug = enableBuildCacheDebug,
        enableBuildScan = enableBuildScan,
        enableOfflineMode = enableOfflineMode,
        enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
        enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
        kotlinDaemonIdleTimeout = kotlinDaemonIdleTimeout,
        addHeapDumpOptions = addHeapDumpOptions,
        connectSubprocessVMToDebugger = enableGradleDebug.toBooleanFlag(),
        gradleVersion = gradleVersion,
        kotlinDaemonDebugPort = kotlinDaemonDebugPort
    )

    buildScriptInjection {
        val registry = project.serviceOf<ToolingModelBuilderRegistry>()
        val builder = KotlinTestModelBuilder(modelClass.name, builder)
        registry.register(builder)
    }

    assertBuildScriptsDoNotReferenceTestTempDirectories()
    assertCacheRedirectorAppliedToSettings()
    writePathReferencesToGradleProperties()
    return withToolingConnection(gradleRunner.projectDir) { connection ->
        val modelBuilder = connection.model(modelClass)
        modelBuilder
            .applyIf(progressListener != null) { addProgressListener(progressListener) }
            .forTasks(tasks.toList())
            .withArguments(buildParams)
            .apply {
                environmentVariables.resolve()?.let { setEnvironmentVariables(it) }
            }
            .get()
    }
}

/**
 * Opens a Tooling API connection to [targetProjectDir], closes it after [use] returns,
 * and shares the distribution selection between the tooling helpers.
 */
private fun <T> TestProject.withToolingConnection(
    targetProjectDir: File,
    use: (ProjectConnection) -> T,
): T {
    // TODO KT-92153 share the connection's Gradle user home with the TestKit dir
    val connector = GradleConnector.newConnector()
        .forProjectDirectory(targetProjectDir)
        .useDistribution(gradleDistributionUri(gradleVersion))
    try {
        return use(connector.connect())
    } finally {
        connector.disconnect()
    }
}

internal fun assumeBuildActionsSupported() {
    Assumptions.assumeFalse(isWindows, "Running build actions is not working on Windows KT-84353")
}

/**
 * Runs a [BuildAction] against a real Tooling API connection to the project,
 * the way an IDE requests models; no task is requested, so the action observes
 * the configured project only, and the run fails when a task executes anyway.
 * The connection targets [targetProjectDir], this project's directory by default,
 * so a multi-project build can serve its subprojects' models.
 * The connection is closed before returning.
 */
fun <T> TestProject.runBuildAction(
    action: BuildAction<T>,
    buildOptions: BuildOptions = this.buildOptions,
    targetProjectDir: File = gradleRunner.projectDir,
): T {
    assumeBuildActionsSupported()
    val executedTaskNames = mutableListOf<String>()
    val taskProgress: (ProgressEvent) -> Unit = { event ->
        if (event is TaskFinishEvent) executedTaskNames += event.descriptor.name
    }
    val buildParams = commonBuildSetup(
        buildArguments = pathReferenceArguments, // the request travels in the action; the arguments carry the path references
        buildOptions = buildOptions,
        enableBuildCacheDebug = false,
        enableBuildScan = enableBuildScan,
        enableOfflineMode = enableOfflineMode,
        enableGradleDaemonMemoryLimitInMb = enableGradleDaemonMemoryLimitInMb,
        enableKotlinDaemonMemoryLimitInMb = enableKotlinDaemonMemoryLimitInMb,
        kotlinDaemonIdleTimeout = kotlinDaemonIdleTimeout,
        addHeapDumpOptions = addHeapDumpOptions,
        connectSubprocessVMToDebugger = enableGradleDebug.toBooleanFlag(),
        gradleVersion = gradleVersion,
        kotlinDaemonDebugPort = kotlinDaemonDebugPort,
    )
    assertBuildScriptsDoNotReferenceTestTempDirectories()
    assertCacheRedirectorAppliedToSettings()
    writePathReferencesToGradleProperties()
    val result = withToolingConnection(targetProjectDir) { connection ->
        // TODO KT-92152 pass the project's environment variables to the action run, like buildModel does
        connection.action(action)
            .addProgressListener(taskProgress)
            .withArguments(buildParams)
            .run()
    }
    // Retrieval observes the configured project: no task executes, not even the build's defaults
    assertEquals(emptyList<String>(), executedTaskNames)
    return result
}

private fun validateDebuggingSocketIsListeningForTestsWithEnv(
    buildResult: Result<BuildResult>,
    overridingEnvironmentVariablesInstantiationBacktrace: Throwable?,
): BuildResult {
    if (buildResult.isSuccess) {
        return buildResult.getOrThrow()
    }
    val exception = buildResult.exceptionOrNull()!!
    val exceptionMessage = exception.fullMessage

    if (!exceptionMessage.contains("AGENT_ERROR_TRANSPORT_INIT")) {
        // This is not a debugger connection issue
        throw exception
    }

    fail(
        buildString {
            appendLine(
                """
                ⚠ withDebug failed to connect to test that was overriding environment variables
                
                To debug a test that runs with environment variables:
                    1. Create run configuration "Remote JVM Debug". Select Debugger Mode: "Listen to remote JVM" and check "Auto restart"
                    2. Specify Host: ${EnableGradleDebug.LOOPBACK_IP} and Port: ${EnableGradleDebug.PORT_FOR_DEBUGGING_KGP_IT_WITH_ENVS}
                    3. Run this run configuration and then run the test under debugger
                """.trimIndent()
            )
            appendLine()
            appendLine("JVM connection failed at ${EnableGradleDebug.LOOPBACK_IP}:${EnableGradleDebug.PORT_FOR_DEBUGGING_KGP_IT_WITH_ENVS} with:")
            appendLine(exceptionMessage)
            appendLine()
            appendLine("Environment variables instantiated at:")
            overridingEnvironmentVariablesInstantiationBacktrace?.backtrace()?.lineSequence()?.drop(1)?.forEach {
                appendLine("  $it")
            }
            appendLine()
        }
    )
}

private fun TestProject.ensureKotlinCompilerArgumentsPluginAppliedCorrectly(buildOptions: BuildOptions) {
    if (this.buildOptions.languageVersion != null || this.buildOptions.languageApiVersion != null) return // plugin is applied
    // plugin's not applied
    check(buildOptions.languageVersion == null && buildOptions.languageApiVersion == null) {
        "Kotlin language or API version passed on the build level, but the plugin wasn't applied"
    }
}

fun TestProject.enableLocalBuildCache(
    buildCacheLocation: Path,
) {
    val settingsFile = if (settingsGradle.exists()) settingsGradle else settingsGradleKts

    settingsFile.append(
        """
        buildCache {
            local {
                directory = ${rebindPathReference("test_local_build_cache", buildCacheLocation)}
            }
        }
        """.trimIndent()
    )
}

fun TestProject.enableStatisticReports(
    type: BuildReportType,
    url: String?,
) {
    gradleProperties.append(
        "\nkotlin.build.report.output=${type.name}\n"
    )

    url?.also {
        gradleProperties.append(
            "\nkotlin.build.report.http.url=$url\n"
        )
    }
}

fun String.wrapIntoBlock(s: String): String =
    """
        |$s {
        |    $this
        |}
        """.trimMargin()

open class GradleProject(
    val projectName: String,
    val projectPath: Path,
    val counter: KGPBaseTest.Counter,
) {
    val buildGradle: Path get() = projectPath.resolve("build.gradle")
    val buildGradleKts: Path get() = projectPath.resolve("build.gradle.kts")
    val settingsGradle: Path get() = projectPath.resolve("settings.gradle")
    val settingsGradleKts: Path get() = projectPath.resolve("settings.gradle.kts")
    val gradleProperties: Path get() = projectPath.resolve("gradle.properties")
    val buildFileNames: Set<String> get() = setOf("build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts")

    fun classesDir(
        sourceSet: String = "main",
        targetName: String? = null,
        language: String = "kotlin",
    ): Path = projectPath.resolve("build/classes/$language/${targetName.orEmpty()}/$sourceSet/")

    fun kotlinClassesDir(
        sourceSet: String = "main",
        targetName: String? = null,
    ): Path = classesDir(sourceSet, targetName, language = "kotlin")

    fun javaClassesDir(
        sourceSet: String = "main",
    ): Path = classesDir(sourceSet, language = "java")

    fun kotlinSourcesDir(
        sourceSet: String = "main",
    ): Path = projectPath.resolve("src/$sourceSet/kotlin")

    fun javaSourcesDir(
        sourceSet: String = "main",
    ): Path = projectPath.resolve("src/$sourceSet/java")

    fun relativeToProject(
        files: List<Path>,
    ): List<Path> = files.map { projectPath.relativize(it) }

    fun generateIdentifier(): String {
        return counter.counter++.toString()
    }

    fun markAsUsingInjections() {
        usesInjections = true
    }

    var usesInjections = false
        private set
}

/**
 * You need at least Gradle "7.0" for supporting environment variables with Gradle runner.
 *
 * [environmentProvider] receives the environment of the current process and returns the complete environment
 * for the build, e.g. `EnvironmentalVariables { it - "CI" }`. The default `null` inherits the environment
 * of the current process unchanged. To add or override variables on top of the current environment,
 * use the secondary constructors taking a map or pairs.
 */
class EnvironmentalVariables @EnvironmentalVariablesOverride constructor(
    private val environmentProvider: ((systemEnvironment: Map<String, String>) -> Map<String, String>)? = null,
) {
    val overridingEnvironmentVariablesInstantiationBacktrace: Throwable? =
        if (environmentProvider != null) Throwable() else null

    /**
     * Adds [environmentalVariables] on top of the environment of the current process.
     */
    @EnvironmentalVariablesOverride
    constructor(environmentalVariables: Map<String, String>) : this(
        // An empty map must not count as an override: it would force a forked daemon and disable `withDebug`
        if (environmentalVariables.isEmpty()) null else ({ systemEnvironment -> systemEnvironment + environmentalVariables })
    )

    @EnvironmentalVariablesOverride
    constructor(vararg environmentalVariables: Pair<String, String>) : this(mapOf(*environmentalVariables))

    /**
     * The complete environment for the build, or `null` to inherit the environment of the current process.
     */
    fun resolve(): Map<String, String>? = environmentProvider?.invoke(System.getenv())

    /**
     * Variables that are added or changed compared to the environment of the current process,
     * i.e. what has to be passed to a child process that inherits the current environment.
     * Variables removed by [environmentProvider] cannot be expressed this way and are not included.
     */
    val environmentalVariables: Map<String, String>
        get() {
            val systemEnvironment = System.getenv()
            return environmentProvider?.invoke(systemEnvironment)
                ?.filter { (key, value) -> systemEnvironment[key] != value }
                .orEmpty()
        }
}

@RequiresOptIn("Environmental variables override may lead to interference of parallel builds")
annotation class EnvironmentalVariablesOverride

@OptIn(EnvironmentalVariablesOverride::class)
class TestProject(
    val gradleRunner: GradleRunner,
    projectName: String,
    projectPath: Path,
    val buildOptions: BuildOptions,
    val gradleVersion: GradleVersion,
    val enableBuildScan: Boolean,
    val enableOfflineMode: Boolean,
    val enableGradleDaemonMemoryLimitInMb: Int?,
    val enableKotlinDaemonMemoryLimitInMb: Int?,
    val kotlinDaemonIdleTimeout: Duration?,
    val addHeapDumpOptions: Boolean,
    val enableGradleDebug: EnableGradleDebug,
    /**
     * A port to debug the Kotlin daemon at.
     * Note that we'll need to let the debugger start listening at this port first *before* the Kotlin daemon is launched.
     */
    val kotlinDaemonDebugPort: Int? = null,
    val environmentVariables: EnvironmentalVariables = EnvironmentalVariables(),
    counter: KGPBaseTest.Counter,
) : GradleProject(projectName, projectPath, counter) {
    fun subProject(name: String) = GradleProject(name, projectPath.resolve(name), counter)

    /**
     * Allows the settings file to miss the cache redirector wiring: for tests that deliberately
     * rewrite the settings without it. See [assertCacheRedirectorAppliedToSettings].
     */
    fun allowMissingCacheRedirector() {
        requiresCacheRedirectorInSettings = false
    }

    var requiresCacheRedirectorInSettings = true
        private set

    private val gradlePropertyPaths = mutableMapOf<String, Path>()

    /**
     * Passes [path] to every build of this project as the Gradle property [name] and returns a script expression that reads it.
     *
     * The expression is valid in Groovy and Kotlin scripts, also inside a double-quoted string template as `"${'$'}{expression}"`.
     * Unlike the path itself, it keeps the script text identical across tests, so Gradle reuses its compiled script cache.
     */
    fun pathReference(name: String, path: Path): String {
        val absolutePath = path.absolute().normalize()
        val boundPath = gradlePropertyPaths.getOrPut(name) { absolutePath }
        check(boundPath == absolutePath) { "Gradle property '$name' is already bound to $boundPath, can't bind it to $absolutePath" }
        return gradlePropertyReference(name)
    }

    /** Like [pathReference], but replaces an earlier binding of [name]. */
    internal fun rebindPathReference(name: String, path: Path): String {
        gradlePropertyPaths[name] = path.absolute().normalize()
        return gradlePropertyReference(name)
    }

    /**
     * `-P` arguments for the [pathReference] bindings.
     * Unlike `gradle.properties`, they also reach buildSrc and included builds.
     */
    internal val pathReferenceArguments: List<String>
        get() = gradlePropertyPaths.map { (name, path) -> "-P$name=$path" }

    /**
     * Writes the [pathReference] bindings to `gradle.properties`, so the project also builds outside TestKit,
     * e.g. when a kept test directory is re-run by hand or by xcodebuild.
     */
    internal fun writePathReferencesToGradleProperties() {
        val existingLines = if (gradleProperties.exists()) gradleProperties.readLines().toSet() else emptySet()
        val missingLines = gradlePropertyPaths
            .map { (name, path) -> "$name=${path.invariantSeparatorsPathString}" }
            .filter { it !in existingLines }
        if (missingLines.isNotEmpty()) {
            gradleProperties.appendText(missingLines.joinToString(separator = "\n", prefix = "\n", postfix = "\n"))
        }
    }

    /** Build script expression for the local repository passed to `project(localRepoDir = ...)`. */
    val localRepositoryReference: String
        get() {
            check(LOCAL_REPOSITORY_GRADLE_PROPERTY in gradlePropertyPaths) {
                "Pass localRepoDir to project() to use the local repository"
            }
            return gradlePropertyReference(LOCAL_REPOSITORY_GRADLE_PROPERTY)
        }

    internal fun useLocalRepository(localRepoDir: Path) {
        pathReference(LOCAL_REPOSITORY_GRADLE_PROPERTY, localRepoDir)
        replaceLocalRepositoryPlaceholder()
    }

    /**
     * Includes another project as a submodule in the current project.
     *
     * - Copies the other project to a directory inside this project.
     * - Updates this project's `settings.gradle(.kts)` with `include(":$newSubmoduleName")`
     *
     * @param otherProjectName The name of the other project to include as a submodule.
     * @param pathPrefix An optional prefix to prepend to the submodule's path. Defaults to an empty string.
     * @param newSubmoduleName An optional new name for the submodule. Defaults to [otherProjectName].
     * @param isKts Whether to update a `settings.gradle.kts` instead of a `settings.gradle` file. Defaults to `false`.
     */
    fun includeOtherProjectAsSubmodule(
        otherProjectName: String,
        pathPrefix: String = "",
        newSubmoduleName: String = otherProjectName,
        isKts: Boolean = settingsGradleKts.exists(),
        localRepoDir: Path? = null,
        configure: GradleProject.() -> Unit = {},
    ) {
        val otherProjectPath = if (pathPrefix.isEmpty()) {
            otherProjectName.testProjectPath
        } else {
            "$pathPrefix/$otherProjectName".testProjectPath
        }
        otherProjectPath.copyRecursively(projectPath.resolve(newSubmoduleName))

        val gradleSettingToUpdate = if (isKts) settingsGradleKts else settingsGradle

        gradleSettingToUpdate.append(
            """

            include(":$newSubmoduleName")
            """.trimIndent()
        )

        localRepoDir?.let {
            pathReference(LOCAL_REPOSITORY_GRADLE_PROPERTY, localRepoDir)
            subProject(newSubmoduleName).replaceLocalRepositoryPlaceholder()
        }
        subProject(newSubmoduleName).configure()
    }

    fun includeOtherProjectAsIncludedBuild(
        otherProjectName: String,
        pathPrefix: String,
        newProjectName: String = otherProjectName,
        configure: GradleProject.() -> Unit = {},
    ) {
        val otherProjectPath = "$pathPrefix/$otherProjectName".testProjectPath
        otherProjectPath.copyRecursively(projectPath.resolve(newProjectName))

        projectPath.resolve(newProjectName).addDefaultSettingsToSettingsGradle()

        if (settingsGradle.exists()) {
            settingsGradle.append(
                """

                    includeBuild '$newProjectName'
                """.trimIndent()
            )
        } else {
            settingsGradleKts.append(
                """

                    includeBuild("$newProjectName")
                """.trimIndent()
            )
        }
        subProject(newProjectName).configure()
    }

    /**
     * Copies a directory from the test data of another project into the current test project.
     *
     * @param otherProjectName The name of the other project whose directory will be copied.
     * @param destination The target path in the current project where the directory will be copied. Defaults to the value of [otherProjectName].
     */
    fun embedDirectoryFromTestData(otherProjectName: String, destination: String = otherProjectName) {
        val otherProjectPath = otherProjectName.testProjectPath
        otherProjectPath.copyRecursively(projectPath.resolve(destination))
    }
}

private fun commonBuildSetup(
    buildArguments: List<String>,
    buildOptions: BuildOptions,
    enableBuildCacheDebug: Boolean,
    enableBuildScan: Boolean,
    enableOfflineMode: Boolean,
    enableGradleDaemonMemoryLimitInMb: Int?,
    enableKotlinDaemonMemoryLimitInMb: Int?,
    kotlinDaemonIdleTimeout: Duration?,
    addHeapDumpOptions: Boolean,
    connectSubprocessVMToDebugger: Boolean,
    gradleVersion: GradleVersion,
    kotlinDaemonDebugPort: Int? = null,
): List<String> {
    val gradleJvmOptions = collectGradleJvmOptions(
        buildOptions.gradleDaemonMemoryLimitInMb ?: enableGradleDaemonMemoryLimitInMb,
        buildOptions.fileLeaksReportFile,
        connectSubprocessVMToDebugger,
        addHeapDumpOptions,
    )
    val kotlinDaemonJvmArgs = collectKotlinJvmArgs(
        buildOptions.kotlinDaemonMemoryLimitInMb ?: enableKotlinDaemonMemoryLimitInMb, kotlinDaemonDebugPort
    )

    /**
     * Encloses each argument into double quotes to properly handle values with whitespaces based on [enclose] value
     */
    fun List<String>.joinToJvmArgsString(enclose: Boolean = true) = if (enclose) {
        joinToString(separator = "\" \"", prefix = "\"", postfix = "\"")
    } else {
        joinToString(separator = " ")
    }

    return buildList {
        // Prepended so that a later duplicate -P argument from buildOptions or from the test itself
        // overrides the infra properties (Gradle takes the last value of a repeated -P)
        addAll(infraGradlePropertyArguments)
        addAll(buildOptions.toArguments(gradleVersion))
        addAll(buildArguments)
        addAll(jdkToolchainConfiguration(gradleVersion))
        // Disable automatic download of android SDK.
        // It should be downloaded in dependencies/android-sdk to enable caching and prevent sdk installation failures.
        add("-Pandroid.builder.sdkDownload=false")
        // Decreasing Gradle daemon idle timeout to 1 min from default 3 hours.
        // This should help with OOM on CI when agents do not have enough free memory available.
        add("-Dorg.gradle.daemon.idletimeout=60000")

        // Decrease lifetime of Kotlin daemon
        if (kotlinDaemonIdleTimeout != null) {
            add("-Dkotlin.daemon.options=\"autoshutdownIdleSeconds=${kotlinDaemonIdleTimeout.inWholeSeconds}\"")
        }
        if (gradleJvmOptions.isNotEmpty()) {
            add("-Dorg.gradle.jvmargs=${gradleJvmOptions.joinToJvmArgsString()}")
        }
        if (enableBuildCacheDebug) add("-Dorg.gradle.caching.debug=true")
        if (enableBuildScan) add("--scan")
        if (enableOfflineMode) add("--offline")
        if (kotlinDaemonJvmArgs.isNotEmpty()) {
            // do not enclose as KGP transforms arguments like "-Xmx1024m" to -"-Xmx1024m": KT-72870
            add("-Pkotlin.daemon.jvmargs=${kotlinDaemonJvmArgs.joinToJvmArgsString(enclose = false)}")
        }
        // Configure a non-default directory to be able to track Kotlin daemons started from the tests
        // Useful for the tests like KGPDaemonsBaseTest
        if (buildOptions.customKotlinDaemonRunFilesDirectory != null) {
            add(
                "-D${CompilerSystemProperties.COMPILE_DAEMON_CUSTOM_RUN_FILES_PATH_FOR_TESTS.property}=" +
                        buildOptions.customKotlinDaemonRunFilesDirectory.normalizedAbsolutePath().toString()
            )
        }
    }
}

// Required toolchains should be pre-installed via repo. Tests should not download any JDKs
private fun jdkToolchainConfiguration(gradleVersion: GradleVersion): List<String> {
    val paramType = if (gradleVersion < GradleVersion.version(TestVersions.Gradle.G_9_0)) "-P" else "-D"
    val jdkLocations = allJdkProperties
        .map { System.getProperty(it) }
        .sortedWith(compareBy { it.toString() })
        .joinToString(separator = ",")

    return listOf(
        "${paramType}org.gradle.java.installations.auto-download=false",
        "${paramType}org.gradle.java.installations.auto-detect=false",
        "${paramType}org.gradle.java.installations.paths=$jdkLocations",
    )
}

private fun collectGradleJvmOptions(
    enableGradleDaemonMemoryLimitInMb: Int?,
    useFileLeakDetectorToFile: Path?,
    connectSubprocessVMToDebugger: Boolean,
    addHeapDumpOptions: Boolean,
): List<String> = buildList {
    if (useFileLeakDetectorToFile != null) {
        val fileLeakDetector = System.getProperty("fileLeakDetectorJar")
        add("-javaagent:${fileLeakDetector}=trace=${useFileLeakDetectorToFile.absolutePathString()}")
    }
    // Limiting Gradle daemon heap size to reduce memory pressure on CI agents
    if (enableGradleDaemonMemoryLimitInMb != null) {
        add("-XX:+UseG1GC")
        add("-Xmx${enableGradleDaemonMemoryLimitInMb}m")
        addAll(heapShrinkingJvmOptions)
    }
    /**
     * This mode is used to debug the target project when the target project has environment variables. There should be someone listening
     * for the debugee on [EnableGradleDebug.LOOPBACK_IP]:[EnableGradleDebug.PORT_FOR_DEBUGGING_KGP_IT_WITH_ENVS] which we check
     * in [validateDebuggingSocketIsListeningForTestsWithEnv]
     */
    if (connectSubprocessVMToDebugger) {
        add("-agentlib:jdwp=transport=dt_socket,server=n,suspend=n,address=${EnableGradleDebug.LOOPBACK_IP}:${EnableGradleDebug.PORT_FOR_DEBUGGING_KGP_IT_WITH_ENVS}")
    }

    if (addHeapDumpOptions) {
        addAll(heapDumpJvmOptions())
    }

    addJacocoRuntimeIfEnabled()
}

private fun MutableList<String>.addJacocoRuntimeIfEnabled() {
    val testCoverageEnabled = System.getProperty("kgp.jacoco.enabled").toBoolean()
    if (!testCoverageEnabled) return

    val jacocoRuntimeJar = System.getProperty("jacocoRuntimeJar") ?: return
    val jacocoDestFile = System.getProperty("jacocoDestFile") ?: return

    // Offline instrumentation: probes are already embedded in bytecode.
    // Add JaCoCo runtime to boot classpath so probes can reach it from any classloader.
    add("-Xbootclasspath/a:$jacocoRuntimeJar")
    // configure jacoco output instead of default task name files
    add("-Djacoco-agent.destfile=${jacocoDestFile}")
    // explicitly configure file strategy, it matches the defaults
    add("-Djacoco-agent.append=true")
    add("-Djacoco-agent.output=file")
}

private fun collectKotlinJvmArgs(
    enableKotlinDaemonMemoryLimitInMb: Int?,
    kotlinDaemonDebugPort: Int?,
): List<String> = buildList {
    if (enableKotlinDaemonMemoryLimitInMb != null) {
        // Limiting Kotlin daemon heap size to reduce memory pressure on CI agents
        add("-Xmx${enableKotlinDaemonMemoryLimitInMb}m")
        addAll(heapShrinkingJvmOptions)
    }
    if (kotlinDaemonDebugPort != null) {
        // Note that we pass "server=n", meaning that we'll need to let the debugger start listening at this port first *before* the
        // Kotlin daemon is launched. That is usually easier than trying to attach the debugger when the Kotlin daemon is launched
        // (currently if we don't attach fast enough, the Kotlin daemon will fail to launch).
        add("-agentlib:jdwp=transport=dt_socket,server=n,suspend=y,address=$kotlinDaemonDebugPort")
    }
}

private val heapShrinkingJvmOptions = listOf(
    "-Xms64m",
    "-XX:MinHeapFreeRatio=10",
    "-XX:MaxHeapFreeRatio=30",
)


private fun TestProject.withBuildSummary(
    buildArguments: List<String>,
    run: () -> Unit,
) {
    try {
        run()
    } catch (t: Throwable) {
        println("<=== Test build: $projectName ===>")
        println("<=== Using Gradle version: ${gradleVersion.version} ===>")
        println("<=== Run arguments: ${buildArguments.joinToString()} ===>")
        println("<=== Project path:  ${projectPath.toAbsolutePath()} ===>")
        throw t
    }
}

/**
 * This property is configured to read konan from the specific directory.
 */
private const val konanDataDirForIntegrationTests = "konanDataDirForIntegrationTests"
val konanDir
    get() =
        System.getProperty(konanDataDirForIntegrationTests)?.let { Path(it) }
            ?: error("Please specify a shared konan directory using \"${konanDataDirForIntegrationTests}\" system property")

/**
 * On changing test kit dir location update related location in 'cleanTestKitCache' task.
 */
internal val testKitDir: Path get() = Path("./build/testKitCache")

/**
 * Use this directory to store some cross-test information, such as [BuildOptions.customKotlinDaemonRunFilesDirectory]
 *
 * Should be preferred over [testKitDir] to avoid potetial clashes.
 *
 * On changing this directory, update related location in 'cleanTestKitCache' task.
 */
internal val kgpTestInfraWorkingDirectory: Path get() = Path("./build/kgpTestInfra")

private val hashAlphabet: List<Char> = buildList {
    addAll('a'..'z')
    addAll('A'..'Z')
    addAll('0'..'9')
}

private fun randomHash(length: Int = 15): String {
    return List(length) { hashAlphabet.random() }.joinToString("")
}

private fun setupProjectFromTestResources(
    projectName: String,
    gradleVersion: GradleVersion,
    tempDir: Path,
    optionalSubDir: String,
): Path {
    val testProjectPath = projectName.testProjectPath
    assertTrue("Test project doesn't exists") { testProjectPath.exists() }
    assertTrue("Test project path isn't a directory") { Files.isDirectory(testProjectPath) }

    return tempDir
        .resolve(gradleVersion.version)
        .resolve(randomHash())
        .resolve(projectName)
        .resolve(optionalSubDir)
        .also {
            testProjectPath.copyRecursively(it)
        }
}

private val String.testProjectPath: Path get() = Paths.get("src", "test", "resources", "testProject", this)

internal fun Path.addDefaultSettingsToSettingsGradle(
    dependencyManagement: DependencyManagement = DependencyManagement.DefaultDependencyManagement(),
    useLocalRepository: Boolean = false,
    overrideCompilerVersion: String? = null,
) {
    addPluginManagementToSettings()
    when (dependencyManagement) {
        is DependencyManagement.DefaultDependencyManagement -> {
            addDependencyManagementToSettings(
                additionalDependencyRepositories = dependencyManagement.additionalRepos,
                useLocalRepository = useLocalRepository,
            )
        }
        is DependencyManagement.DisabledDependencyManagement -> {}
    }
    if (overrideCompilerVersion != null) {
        addCompilerVersionOverrideToSettings(overrideCompilerVersion)
    }
}

private fun Path.addDependencyRepositoriesToBuildScript(
    additionalDependencyRepositories: Set<String>,
    useLocalRepository: Boolean = false,
) {
    val buildGradle = resolve("build.gradle")
    val buildGradleKts = resolve("build.gradle.kts")
    val settingsGradle = resolve("settings.gradle")
    val settingsGradleKts = resolve("settings.gradle.kts")
    when {
        buildGradle.exists() -> buildGradle.modify {
            it.insertBlockToBuildScriptAfterPluginsAndImports(
                getGroovyRepositoryBlock(additionalDependencyRepositories, useLocalRepository).wrapWithAllProjectBlock()
            )
        }

        buildGradleKts.exists() -> buildGradleKts.modify {
            it.insertBlockToBuildScriptAfterPluginsAndImports(
                getKotlinRepositoryBlock(additionalDependencyRepositories, useLocalRepository).wrapWithAllProjectBlock()
            )
        }

        settingsGradle.exists() -> buildGradle
            .writeText(
                getGroovyRepositoryBlock(
                    additionalDependencyRepositories,
                    useLocalRepository
                ).wrapWithAllProjectBlock()
            )

        settingsGradleKts.exists() -> buildGradleKts
            .writeText(
                getKotlinRepositoryBlock(
                    additionalDependencyRepositories,
                    useLocalRepository
                ).wrapWithAllProjectBlock()
            )

        else -> error("No build-file or settings file found")
    }

    if (resolve("buildSrc").exists()) {
        resolve("buildSrc").addDependencyRepositoriesToBuildScript(additionalDependencyRepositories, useLocalRepository)
    }
}

private fun String.wrapWithAllProjectBlock(): String =
    """
    |
    |allprojects {
    |    $this
    |}
    |
    """.trimMargin()

internal fun String.insertBlockToBuildScriptAfterPluginsAndImports(blockToInsert: String): String {
    val importsPattern = Regex("^import.*$", RegexOption.MULTILINE)
    val pluginsBlockPattern = Regex("plugins\\s*\\{[^}]*}", RegexOption.DOT_MATCHES_ALL)

    val lastImportIndex = importsPattern.findAll(this).maxOfOrNull { it.range.last }
    val pluginBlockEndIndex = pluginsBlockPattern.find(this)?.range?.last

    val insertionIndex = listOfNotNull(lastImportIndex, pluginBlockEndIndex).maxOrNull() ?: return blockToInsert + this

    return StringBuilder(this).insert(insertionIndex + 1, "\n$blockToInsert\n").toString()
}

internal fun String.insertBlockToBuildScriptAfterPluginManagementAndImports(blockToInsert: String): String {
    val importsPattern = Regex("^import.*$", RegexOption.MULTILINE)
    val pluginManagementBlockStartPattern = Regex("pluginManagement\\s*\\{")

    val lastImportIndex = importsPattern.findAll(this).maxOfOrNull { it.range.last }
    val pluginManagementBlockStartingIndex = pluginManagementBlockStartPattern.find(this)?.range?.last
    val pluginManagementBlockEndIndex = pluginManagementBlockStartingIndex?.let { findMatchingBraceIndex(it) }
    if (pluginManagementBlockEndIndex == -1) throw IllegalStateException("Could not find a matching '}' for plugin management block:\n$this")

    val insertionIndex = listOfNotNull(lastImportIndex, pluginManagementBlockEndIndex).maxOrNull() ?: return blockToInsert + this

    return StringBuilder(this).insert(insertionIndex + 1, "\n$blockToInsert\n").toString()
}

/**
 * Finds the index of the matching closing brace '}' for the opening brace '{' located at the specified index.
 * The function accounts for nested braces and ensures proper matching based on nesting levels.
 *
 * @param openBraceIndex The index of the opening brace '{' in the string.
 * @return The index of the corresponding closing brace '}' if matching is found, or -1 if no match exists.
 */
private fun String.findMatchingBraceIndex(openBraceIndex: Int): Int {
    if (get(openBraceIndex) != '{') return -1

    var nestingLevel = 0

    for (i in openBraceIndex until length) {
        when (get(i)) {
            '{' -> nestingLevel++
            '}' -> {
                nestingLevel--
                if (nestingLevel == 0) {
                    return i
                }
            }
        }
    }

    return -1
}

internal fun String.insertBlockToBuildScriptAfterImports(blockToInsert: String): String {
    val importsPattern = Regex("^import.*$", RegexOption.MULTILINE)

    val lastImportIndex = importsPattern.findAll(this).maxOfOrNull { it.range.last } ?: return blockToInsert + this
    return StringBuilder(this).insert(lastImportIndex + 1, "\n$blockToInsert\n").toString()
}


internal fun Path.addPluginManagementToSettings() {
    val buildGradle = resolve("build.gradle")
    val buildGradleKts = resolve("build.gradle.kts")
    val settingsGradle = resolve("settings.gradle")
    val settingsGradleKts = resolve("settings.gradle.kts")
    when {
        settingsGradle.exists() -> settingsGradle.modify {
            if (!it.contains("pluginManagement {")) {
                """
                |$DEFAULT_GROOVY_SETTINGS_FILE
                |
                |$it
                |""".trimMargin()
            } else {
                it
            }
        }

        settingsGradleKts.exists() -> settingsGradleKts.modify {
            if (!it.contains("pluginManagement {")) {
                """
                |$DEFAULT_KOTLIN_SETTINGS_FILE
                |
                |$it
                """.trimMargin()
            } else {
                it
            }
        }

        buildGradle.exists() -> settingsGradle.writeText(DEFAULT_GROOVY_SETTINGS_FILE)
        buildGradleKts.exists() -> settingsGradleKts.writeText(DEFAULT_KOTLIN_SETTINGS_FILE)

        else -> error("No build-file or settings file found")
    }

    if (resolve("buildSrc").exists()) {
        resolve("buildSrc").addPluginManagementToSettings()
    }
}


internal fun Path.addCompilerVersionOverrideToSettings(compilerVersion: String) {
    val buildGradle = resolve("build.gradle")
    val buildGradleKts = resolve("build.gradle.kts")
    val settingsGradle = resolve("settings.gradle")
    val settingsGradleKts = resolve("settings.gradle.kts")
    when {
        settingsGradle.exists() -> settingsGradle.append(getGroovyCompilerVersionBlock(compilerVersion))
        settingsGradleKts.exists() -> settingsGradleKts.append(getKtsCompilerVersionBlock(compilerVersion))
        buildGradle.exists() -> settingsGradle.writeText(getGroovyCompilerVersionBlock(compilerVersion))
        buildGradleKts.exists() -> settingsGradleKts.writeText(getKtsCompilerVersionBlock(compilerVersion))
        else -> error("No build-file or settings file found")
    }
}

private fun getKtsCompilerVersionBlock(compilerVersion: String) = """
    gradle.lifecycle.beforeProject {
        val action = Action<Any> {
            val ext = extensions.getByName("kotlin")
            val method = ext.javaClass.getMethod("getCompilerVersion")
            val property = method.invoke(ext)
            @Suppress("UNCHECKED_CAST")
            (property as org.gradle.api.provider.Property<Any>).set("$compilerVersion")
        }
        plugins.withId("org.jetbrains.kotlin.jvm", action)
        plugins.withId("org.jetbrains.kotlin.multiplatform", action)
    }
""".trimIndent()

private fun getGroovyCompilerVersionBlock(compilerVersion: String) = """
    gradle.lifecycle.beforeProject {     
        plugins.withId("org.jetbrains.kotlin.jvm") {
            extensions.getByName("kotlin").compilerVersion = "$compilerVersion"
        }
        plugins.withId("org.jetbrains.kotlin.multiplatform") {
            extensions.getByName("kotlin").compilerVersion = "$compilerVersion"
        }
    }
""".trimIndent()

internal fun Path.addDependencyManagementToSettings(
    gradleRepositoriesMode: RepositoriesMode = RepositoriesMode.PREFER_SETTINGS,
    additionalDependencyRepositories: Set<String>,
    useLocalRepository: Boolean = false,
) {
    val buildGradle = resolve("build.gradle")
    val buildGradleKts = resolve("build.gradle.kts")
    val settingsGradle = resolve("settings.gradle")
    val settingsGradleKts = resolve("settings.gradle.kts")
    when {
        settingsGradle.exists() -> settingsGradle.modify {
            if (!it.contains("dependencyManagement {")) {
                """
                |$it
                |
                |${
                    getGroovyDependencyManagementBlock(
                        gradleRepositoriesMode,
                        additionalDependencyRepositories,
                        useLocalRepository
                    )
                }
                """.trimMargin()
            } else {
                it
            }
        }

        settingsGradleKts.exists() -> settingsGradleKts.modify {
            if (!it.contains("dependencyManagement {")) {
                """
                |$it
                |
                |${
                    getKotlinDependencyManagementBlock(
                        gradleRepositoriesMode,
                        additionalDependencyRepositories,
                        useLocalRepository
                    )
                }
                """.trimMargin()
            } else {
                it
            }
        }

        buildGradle.exists() -> settingsGradle
            .writeText(
                getGroovyDependencyManagementBlock(
                    gradleRepositoriesMode,
                    additionalDependencyRepositories,
                    useLocalRepository
                )
            )

        buildGradleKts.exists() -> settingsGradleKts
            .writeText(
                getKotlinDependencyManagementBlock(
                    gradleRepositoriesMode,
                    additionalDependencyRepositories,
                    useLocalRepository
                )
            )

        else -> error("No build-file or settings file found")
    }

    if (resolve("buildSrc").exists()) {
        resolve("buildSrc").addDependencyManagementToSettings(gradleRepositoriesMode, additionalDependencyRepositories, useLocalRepository)
    }
}

private fun TestProject.agreeToBuildScanService(gradleVersion: GradleVersion) {
    val settingsFile = if (settingsGradle.exists()) settingsGradle else settingsGradleKts
    if (gradleVersion < GradleVersion.version(TestVersions.Gradle.G_9_5)) {
        settingsFile.appendText(
            """
            |                    
            |gradleEnterprise {
            |    buildScan {
            |        termsOfServiceUrl = "https://gradle.com/terms-of-service"
            |         termsOfServiceAgree = "yes"
            |    }
            |}
            """.trimMargin()
        )
    } else {
        settingsFile.appendText(
            """
            |
            |develocity {
            |    buildScan {
            |        termsOfUseUrl = "https://gradle.com/help/legal-terms-of-use"
            |        termsOfUseAgree = "yes"
            |    }
            |}
            """.trimMargin()
        )
    }
}

private fun BuildResult.printBuildScanUrl() {
    val buildScanUrl = output
        .lineSequence()
        .firstOrNull { it.contains("https://gradle.com/s/") }
        ?.replaceBefore("https://gradle", "")
    if (buildScanUrl != null) {
        println("Build scan url: $buildScanUrl")
    } else {
        // It is ok to not fail the build as Develocity server may be down or have temporary issues.
        // In such a case, we should not fail the whole test suite.
        printBuildOutput()
    }
}

private fun TestProject.setupNonDefaultJdk(pathToJdk: File) {
    gradleProperties.modify {
        """
        |org.gradle.java.home=${pathToJdk.normalizedAbsolutePath().toString().normalizePath()}
        |
        |$it
        """.trimMargin()
    }
}

internal fun TestProject.runShellCommands(path: Path = projectPath, commands: MutableList<List<String>>.() -> Unit = {}) {
    val commandsList = mutableListOf<List<String>>()
    commands(commandsList)

    commandsList.forEach {
        runProcess(
            it,
            path.toFile(),
            environmentVariables.environmentalVariables
        ).apply {
            assertTrue(isSuccessful, output)
        }
    }
}

internal fun Path.enableAndroidSdk() {
    val androidSdk = KtTestUtil.findAndroidSdk()
    resolve("local.properties")
        .also { if (!it.exists()) it.createFile() }
        .appendText(
            """
            sdk.dir=${androidSdk.normalizedAbsolutePath().toString().normalizePath()}
            """.trimIndent()
        )
    acceptAndroidSdkLicenses(androidSdk)
    applyAndroidTestFixes()
}

/**
 * The `cacheRedirectorEnabled=…` line of the repository root `gradle.properties`:
 * the redirector status every test project build must run with.
 */
internal val cacheRedirectorStatusLine: String =
    Path("../../../gradle.properties")
        .readText()
        .lineSequence()
        .first { it.startsWith("cacheRedirectorEnabled") }

/**
 * Mandatory infra properties passed as command line arguments to every Gradle invocation of the test
 * infra (through [commonBuildSetup]), including the Tooling API connections of `buildModel` and
 * `runBuildAction`. Command line arguments also reach buildSrc and included builds and, unlike the
 * projects' `gradle.properties`, cannot be lost when a test rewrites project files mid-test.
 *
 * The same properties are written to the projects' `gradle.properties` (by [enableCacheRedirector] and
 * `applyAndroidTestFixes`) as the fallback for builds started outside the runner: xcodebuild build
 * phases, `makeSnapshotTo` snapshots, and manual reruns of a kept test directory.
 *
 * A test overrides a property by passing its own `-P<name>=<value>` build argument: later arguments win.
 */
internal val infraGradlePropertyArguments: List<String> = listOf(
    "-P$cacheRedirectorStatusLine",
    "-Ptest.fixes.android.debugKeystore=${androidDebugKeystorePath.invariantSeparatorsPathString}",
)

internal fun Path.enableCacheRedirector() {
    // Path relative to the current Gradle module project dir
    val redirectorScript =
        Path("../../../repo/gradle-settings-conventions/cache-redirector/src/main/kotlin/cache-redirector.settings.gradle.kts")
    assert(redirectorScript.exists()) {
        "$redirectorScript does not exist! Please provide correct path to 'cache-redirector.settings.gradle.kts' file."
    }
    val gradleDir = resolve("gradle").also { it.createDirectories() }
    redirectorScript.copyTo(gradleDir.resolve("cache-redirector.settings.gradle.kts"))

    // Fallback for builds started outside the runner; runner builds get the property
    // as a command line argument from [infraGradlePropertyArguments]
    resolve("gradle.properties")
        .also { if (!it.exists()) it.createFile() }
        .appendText(
            """
            |
            |$cacheRedirectorStatusLine
            |
            """.trimMargin()
        )

    val settingsGradle = resolve("settings.gradle")
    val settingsGradleKts = resolve("settings.gradle.kts")
    when {
        settingsGradle.exists() -> settingsGradle.modify {
            """
            |${it.substringBefore("pluginManagement {")}
            |pluginManagement {
            |    apply from: 'gradle/cache-redirector.settings.gradle.kts'
            |${it.substringAfter("pluginManagement {")}
            """.trimMargin()
        }
        settingsGradleKts.exists() -> settingsGradleKts.modify {
            """
            |${it.substringBefore("pluginManagement {")}
            |pluginManagement {
            |    apply(from = "gradle/cache-redirector.settings.gradle.kts")
            |${it.substringAfter("pluginManagement {")}
            """.trimMargin()
        }
    }
}

/**
 * Asserts the cache redirector is still wired into the project's settings file: [enableCacheRedirector]
 * injected the `apply from:` line during `project()` setup, but a test may have rewritten the settings
 * since. Without the wiring the redirector is silently off: repositories resolve against origin URLs,
 * which is slow locally and blocked on CI.
 *
 * Runs before every runner build, which also covers the xcodebuild flow: `prepareForXcodebuild` runs
 * a runner build first. A test that deliberately needs bare settings opts out with
 * [TestProject.allowMissingCacheRedirector].
 */
internal fun TestProject.assertCacheRedirectorAppliedToSettings() {
    if (!requiresCacheRedirectorInSettings) return

    val settingsFile = listOf(settingsGradle, settingsGradleKts).firstOrNull(Path::exists)
    val redirectorWired = settingsFile != null &&
            projectPath.resolve("gradle").resolve("cache-redirector.settings.gradle.kts").exists() &&
            settingsFile.readText().contains("cache-redirector.settings.gradle.kts")

    if (!redirectorWired) {
        fail(
            """
            The cache redirector is no longer wired into the settings file of $projectPath
            (${settingsFile?.fileName ?: "no settings.gradle(.kts) found"}).
            Without it repositories resolve against origin URLs: slow locally, blocked on CI.
            Restore the 'apply from: gradle/cache-redirector.settings.gradle.kts' line that the
            'project()' setup added to pluginManagement, or opt out with 'allowMissingCacheRedirector()'
            if the test deliberately needs bare settings.
            """.trimIndent()
        )
    }
}

private fun GradleProject.addHeapDumpOptions() {
    addPropertyToGradleProperties(
        propertyName = "org.gradle.jvmargs",
        heapDumpJvmOptions(quotePath = true).associateBy { it.substringBefore('=') },
    )
}

private fun heapDumpJvmOptions(quotePath: Boolean = false): List<String> {
    val heapDumpPath = Path(System.getProperty("user.dir")).resolve("build").absolute().normalize().invariantSeparatorsPathString
    val formattedHeapDumpPath = if (quotePath) "\"$heapDumpPath\"" else heapDumpPath
    return listOf(
        "-XX:+HeapDumpOnOutOfMemoryError",
        "-XX:HeapDumpPath=$formattedHeapDumpPath",
    )
}

private const val SINGLE_NATIVE_TARGET_PLACEHOLDER = "<SingleNativeTarget>"
private const val LOCAL_REPOSITORY_PLACEHOLDER = "<localRepo>"

private fun TestProject.configureSingleNativeTarget(
    configureSubProjects: Boolean = false,
    preset: String = HostManager.host.presetName,
) {
    val buildScript = if (buildGradle.exists()) buildGradle else buildGradleKts
    buildScript.modify {
        it.replace(SINGLE_NATIVE_TARGET_PLACEHOLDER, preset)
    }
    if (configureSubProjects) {
        configureSingleNativeTargetInSubFolders(preset)
    }
}

private fun TestProject.configureSingleNativeTargetInSubFolders(preset: String = HostManager.host.presetName) {
    projectPath.walk()
        .filter { it.isRegularFile() && (it.name == "build.gradle.kts" || it.name == "build.gradle") }
        .forEach { file ->
            file.modify {
                it.replace(SINGLE_NATIVE_TARGET_PLACEHOLDER, preset)
            }
        }
}

/**
 * Replaces the [LOCAL_REPOSITORY_PLACEHOLDER] in template build scripts with a reference to the [LOCAL_REPOSITORY_GRADLE_PROPERTY].
 * The placeholder is always used inside a double-quoted string, so the reference is inserted as a string template.
 */
internal fun GradleProject.replaceLocalRepositoryPlaceholder() {
    projectPath.walk()
        .filter { it.isRegularFile() && it.name in buildFileNames }
        .forEach { file ->
            file.modify { it.replace(LOCAL_REPOSITORY_PLACEHOLDER, "\${${gradlePropertyReference(LOCAL_REPOSITORY_GRADLE_PROPERTY)}}") }
        }
}

internal fun TestProject.enableStableConfigurationCachePreview() {
    val settingsFile = if (settingsGradleKts.exists()) {
        settingsGradleKts
    } else {
        settingsGradle
    }
    settingsFile.append(
        """
            |
            |enableFeaturePreview("STABLE_CONFIGURATION_CACHE")
            """.trimMargin()
    )
}

/**
 * Represents different types of dependency management provided to tests.
 */
sealed interface DependencyManagement {
    class DefaultDependencyManagement(val additionalRepos: Set<String> = emptySet()) : DependencyManagement
    data object DisabledDependencyManagement : DependencyManagement
}

/**
 * Resolves the temporary local repository path for the test with the specified Gradle version.
 */
fun KGPBaseTest.defaultLocalRepo(gradleVersion: GradleVersion): Path = workingDir.resolve(gradleVersion.version).resolve("repo")

// https://developer.android.com/studio/intro/update.html#download-with-gradle
private fun acceptAndroidSdkLicenses(androidHome: File) {
    val sdkLicensesDir = androidHome.resolve("licenses")
    if (!sdkLicensesDir.exists()) sdkLicensesDir.mkdirs()

    val sdkLicenses = listOf(
        "8933bad161af4178b1185d1a37fbf41ea5269c55",
        "d56f5187479451eabf01fb78af6dfcb131a6481e",
        "24333f8a63b6825ea9c5514f83c2829b004d1fee",
    )
    val sdkPreviewLicense = "84831b9409646a918e30573bab4c9c91346d8abd"

    val sdkLicenseFile = sdkLicensesDir.resolve("android-sdk-license")
    if (!sdkLicenseFile.exists()) {
        sdkLicenseFile.createNewFile()
        sdkLicenseFile.writeText(
            sdkLicenses.joinToString(separator = "\n")
        )
    } else {
        sdkLicenses
            .subtract(
                sdkLicenseFile.readText().lines()
            )
            .forEach {
                sdkLicenseFile.appendText("$it\n")
            }
    }

    val sdkPreviewLicenseFile = sdkLicensesDir.resolve("android-sdk-preview-license")
    if (!sdkPreviewLicenseFile.exists()) {
        sdkPreviewLicenseFile.writeText(sdkPreviewLicense)
    } else {
        if (sdkPreviewLicense != sdkPreviewLicenseFile.readText().trim()) {
            sdkPreviewLicenseFile.writeText(sdkPreviewLicense)
        }
    }
}

/**
 * Indicates if the test and the Gradle build started by the test should run in the same process.
 * This setup allows using a single debugger for both the test and the build process (including build script injections).
 *
 * Add `kotlin.gradle.autoDebugIT=false` to `local.properties` to opt out of implicit withDebug when debugging the tests in IDE.
 */
enum class EnableGradleDebug {
    DISABLED,
    ENABLED,
    AUTO;

    fun toBooleanFlag(): Boolean {
        return when (this) {
            DISABLED -> false
            ENABLED -> true
            AUTO -> System.getProperty("kotlin.gradle.autoDebugIT").toBoolean() &&
                    ManagementFactory.getRuntimeMXBean().inputArguments.toString().contains("-agentlib:jdwp")
        }
    }

    companion object {
        const val LOOPBACK_IP = "127.0.0.1"
        const val PORT_FOR_DEBUGGING_KGP_IT_WITH_ENVS = 5100
    }
}

private fun Throwable.backtrace(): String = StringWriter().use {
    PrintWriter(it).use(this::printStackTrace)
    it
}.toString()

fun TestProject.applyKotlinEcosystemSettingsPlugin() {
    addEcosystemPluginToBuildScriptCompilationClasspath()
    settingsBuildScriptInjection {
        settings.plugins.apply("org.jetbrains.kotlin.ecosystem")
    }
}

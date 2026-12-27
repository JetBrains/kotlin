import TestProperty.*
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Usage
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.*
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.environment
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.newInstance
import org.gradle.kotlin.dsl.project
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget
import java.io.File
import javax.inject.Inject

private enum class TestProperty(shortName: String) {
    // Use a separate Gradle property to pass Kotlin/Native home to tests: "kotlin.internal.native.test.nativeHome".
    // Don't use "kotlin.native.home" and similar properties for this purpose, as these properties may have undesired
    // effect on other Gradle tasks (ex: :kotlin-native:dist) that might be executed along with test task.
    KOTLIN_NATIVE_HOME("nativeHome"),
    COMPILER_CLASSPATH("compilerClasspath"),
    COMPILER_PLUGINS("compilerPlugins"),
    CUSTOM_KLIBS("customKlibs"),
    CUSTOM_KOTLIN_NATIVE_HOME("customNativeHome"),
    TEST_TARGET("target"),
    TEST_EXECUTOR("executor"),
    CUSTOM_SDK("customSdk"),
    EXPECTED_FAILURES("expectedFailures"),
    TEST_MODE("mode"),
    TEST_KIND("testKind"),
    FORCE_STANDALONE("forceStandalone"), // This is not passed directly into the test infra but transformed into TEST_KIND.
    COMPILE_ONLY("compileOnly"),
    OPTIMIZATION_MODE("optimizationMode"),
    USE_THREAD_STATE_CHECKER("useThreadStateChecker"),
    GC_TYPE("gcType"),
    GC_SCHEDULER("gcScheduler"),
    ALLOCATOR("alloc"),
    PAGED_ALLOCATOR("pagedAllocator"),
    CACHE_MODE("cacheMode"),
    EXECUTION_TIMEOUT("executionTimeout"),
    SANITIZER("sanitizer"),
    BINARY_OPTIONS("binaryOptions"),
    SHARED_TEST_EXECUTION("sharedTestExecution"),
    EAGER_GROUP_CREATION("eagerGroupCreation"),
    XCTEST_FRAMEWORK("xctest"),
    TEAMCITY("teamcity"),
    MINIDUMP_ANALYZER("minidumpAnalyzer"),
    USE_PROVISIONED_XCODE("useProvisionedXcode"),
    JDK_VERSION("jdkVersion"),
    DEPEND_ON_PLATFORM_LIBS("dependOnPlatformLibs"),
    COMPRESSED_REFS("compressedRefs"),
    EXTERNAL_LIBRARIES_ROOTS("externalLibrariesRoots"),
    ;

    val fullName = "kotlin.internal.native.test.$shortName"

    /**
     * Shorter version to make DX a bit nicer.
     */
    val shortName = "kn.$shortName"
}

private open class NativeArgsProvider @Inject constructor(
    project: Project,
    objects: ObjectFactory,
    providers: ProviderFactory,
    requirePlatformLibs: Boolean,
) : CommandLineArgumentProvider {
    @get:Input
    @get:Optional
    protected val testTarget = providers.testProperty(TEST_TARGET)

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    protected val testExecutor = providers.nativeTestFile(project.rootDir, TEST_EXECUTOR)

    @get:InputDirectory
    @get:Optional
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    protected val customSdk = providers.nativeTestFile(project.rootDir, CUSTOM_SDK)

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    protected val expectedFailures = providers.nativeTestFile(project.rootDir, EXPECTED_FAILURES)

    @get:Input
    @get:Optional
    protected val testMode = providers.testProperty(TEST_MODE)

    @get:Input
    @get:Optional
    protected val forceStandalone = providers.testProperty(FORCE_STANDALONE)

    @get:Input
    @get:Optional
    protected val testKind = providers.testProperty(TEST_KIND).orElse(forceStandalone.map { "STANDALONE" })

    @get:Input
    @get:Optional
    protected val compileOnly = providers.testProperty(COMPILE_ONLY)

    @get:Input
    @get:Optional
    val optimizationMode = objects.property(String::class.java).convention(providers.testProperty(OPTIMIZATION_MODE))

    @get:Input
    @get:Optional
    protected val useThreadStateChecker = providers.testProperty(USE_THREAD_STATE_CHECKER)

    @get:Input
    @get:Optional
    protected val gcType = providers.testProperty(GC_TYPE)

    @get:Input
    @get:Optional
    protected val binaryOptions = providers.testProperty(BINARY_OPTIONS)

    @get:Input
    @get:Optional
    protected val gcScheduler = providers.testProperty(GC_SCHEDULER)

    @get:Input
    @get:Optional
    protected val allocator = providers.testProperty(ALLOCATOR)

    @get:Input
    @get:Optional
    protected val pagedAllocator = providers.testProperty(PAGED_ALLOCATOR)

    @get:Input
    @get:Optional
    protected val cacheMode = providers.testProperty(CACHE_MODE)

    @get:Input
    @get:Optional
    protected val executionTimeout = providers.testProperty(EXECUTION_TIMEOUT)

    @get:Input
    @get:Optional
    protected val sanitizer = providers.testProperty(SANITIZER)

    @get:Input
    @get:Optional
    protected val sharedTestExecution = providers.testProperty(SHARED_TEST_EXECUTION)

    @get:Input
    @get:Optional
    protected val eagerGroupCreation = providers.testProperty(EAGER_GROUP_CREATION)

    @get:Input
    @get:Optional
    protected val xctestFramework = providers.testProperty(XCTEST_FRAMEWORK)

    @get:Input
    @get:Optional
    protected val compressedRefs = providers.testProperty(COMPRESSED_REFS)

    private val xcTestEnabled = xctestFramework.map { it == "true" }.orElse(false)

    // XCTest depends on platform libraries, so platform libraries must be available.
    @get:Input
    protected val dependOnPlatformLibs = xcTestEnabled.map { it || requirePlatformLibs || customSdk.isPresent }

    @get:Input
    protected val teamcity: Boolean = project.kotlinBuildProperties.isTeamcityBuild.get()

    @get:Input
    protected val useProvisionedXcode: Boolean = project.useProvisionedXcode()

    @get:Internal
    protected val customNativeHome: Provider<String> = if (customSdk.isPresent) {
        val root = project.rootDir
        providers.testProperty(KOTLIN_NATIVE_HOME).orElse(providers.gradleProperty("konan.home")).map { path ->
            require(path.isNotBlank()) { "Specify a Kotlin/Native distribution directory." }
            root.resolve(path).normalize().path
        }
    } else {
        providers.testProperty(KOTLIN_NATIVE_HOME)
    }

    // The Gradle dependency caches: the klibs resolved from there are external libraries for the compiler under test,
    // the same way KGP treats them (Gradle user home via `-Xauto-cache-from`).
    @get:Internal
    protected val externalLibrariesRoots: List<File> = listOfNotNull(
        project.gradle.gradleUserHomeDir,
        providers.environmentVariable("GRADLE_RO_DEP_CACHE").orNull?.takeIf { it.isNotEmpty() }?.let(::File),
    )

    @get:Classpath
    val customCompilerDependencies: ConfigurableFileCollection = objects.fileCollection()

    @get:Classpath
    val compilerPluginDependencies: ConfigurableFileCollection = objects.fileCollection()

    @get:Classpath
    val customTestDependencies: ConfigurableFileCollection = objects.fileCollection()

    @get:Classpath
    @get:Optional
    val customCompilerDist: DirectoryProperty = objects.directoryProperty()

    @get:Input
    val testTargetWithDefault = testTarget.orElse(HostManager.hostName)

    @get:Internal
    protected val internalNativeHomeDir: Provider<File> = customNativeHome.map { File(it) }
        .orElse(project.project(":kotlin-native").isolated.projectDirectory.dir("dist").asFile)

    @get:Classpath
    protected val nativeHome: ConfigurableFileCollection = objects.fileCollection().apply {
        if (customNativeHome.isPresent) {
            from(customNativeHome)
        } else if (customSdk.isPresent) {
            // The SDK supplies the runtime and platform libraries. No host caches are usable.
            val dist = project.project(":kotlin-native").isolated.projectDirectory.dir("dist")
            from(dist.dir("bin"), dist.dir("konan"), dist.dir("tools"), dist.dir("klib/common"))
            builtBy(":kotlin-native:distCompiler", ":kotlin-native:distStdlib")
        } else {
            val nativeHomeBuiltBy: Provider<List<String>> = testTarget.map {
                listOfNotNull(
                    ":kotlin-native:${it}CrossDist",
                    if (dependOnPlatformLibs.get()) ":kotlin-native:${it}PlatformLibs" else null,
                )
            }.orElse(
                listOfNotNull(
                    ":kotlin-native:dist",
                    if (dependOnPlatformLibs.get()) ":kotlin-native:distPlatformLibs" else null,
                )
            )

            val distDir = project.project(":kotlin-native").isolated.projectDirectory.dir("dist")
            if (!dependOnPlatformLibs.get()) {
                from(distDir.dir("bin/"))
                from(distDir.dir("konan/"))
                from(distDir.dir("tools/"))
                from(distDir.dir("klib/common/"))
                from(distDir.dir("klib/cache/${testTargetWithDefault.get()}-gSTATIC-system/stdlib-per-file-cache/"))
            } else {
                from(distDir)
            }
            builtBy(nativeHomeBuiltBy.get())
        }
    }

    // Ordinary test classpaths ignore the revision marker. Release SDK validation consumes it.
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    protected val sdkCompilerRevision = objects.fileCollection().apply {
        if (customSdk.isPresent) from(internalNativeHomeDir.map { it.resolve("konan/compiler.revision") })
    }

    @Classpath
    protected val compilerClasspath: ConfigurableFileCollection = objects.fileCollection().apply {
        if (customNativeHome.isPresent) {
            from(customNativeHome.map { File(it, "konan/lib/kotlin-native-compiler-embeddable.jar") })
        } else {
            from(
                project.configurations.detachedConfiguration(
                    project.dependencies.project(":kotlin-native:prepare:kotlin-native-compiler-embeddable"),
                )
            )
        }
        from(customCompilerDependencies)
    }

    @get:Classpath
    val xcTestConfiguration: ConfigurableFileCollection = objects.fileCollection().apply {
        val isAppleTarget: Provider<Boolean> =
            testTargetWithDefault.map { KonanTarget.predefinedTargets[it]?.family?.isAppleFamily ?: false }.orElse(false)
        if (xcTestEnabled.get() && isAppleTarget.get()) {
            from(project.configurations.create("kotlinTestNativeXCTest") {
                isTransitive = false
                attributes {
                    attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_API))
                    attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
                    attribute(KotlinNativeTarget.konanTargetAttribute, testTargetWithDefault.get())
                }
                dependencies.add(project.dependencies.project(path = ":native:kotlin-test-native-xctest"))
            })
        }
    }

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE) // it doesn't matter at all how is this analyzer named, or where it's placed
    @get:Optional
    protected val minidumpAnalyzer: ConfigurableFileCollection = objects.fileCollection().apply {
        if (HostManager.hostIsMac) {
            val fileCollection = project.configurations.detachedConfiguration(
                project.dependencies.project(":kotlin-native:tools:minidump-analyzer"),
            ).also {
                it.attributes {
                    attribute(Usage.USAGE_ATTRIBUTE, objects.named("native-executable"))
                }
            }
            from(fileCollection)
        }
    }

    override fun asArguments(): Iterable<String> {
        val customKlibs = customTestDependencies.files + xcTestConfiguration.files
        val executor = testExecutor.orNull
        val sdk = customSdk.orNull
        if (sdk != null) {
            require(!testTarget.isPresent) { "Use either -Pkn.customSdk or -Pkn.target." }
            require(executor != null || compileOnly.orNull == "true") {
                "Specify -Pkn.executor=<executable> or -Pkn.compileOnly=true for a custom SDK."
            }
            require(cacheMode.orNull == null || cacheMode.get() == "NO") { "Custom SDK tests require -Pkn.cacheMode=NO." }
            require(!xcTestEnabled.get()) { "Custom SDK tests do not support XCTest." }
        }
        if (executor != null) {
            require(executor.isFile && executor.canExecute()) { "Expected an executable file for -Pkn.executor: '$executor'." }
            require(compileOnly.orNull != "true") { "Use either -Pkn.executor or -Pkn.compileOnly=true." }
        }
        return listOfNotNull(
            "-D${KOTLIN_NATIVE_HOME.fullName}=${internalNativeHomeDir.get().absolutePath}",
            "-D${COMPILER_CLASSPATH.fullName}=${
                compilerClasspath.files.takeIf { it.isNotEmpty() }?.joinToString(File.pathSeparator) { it.absolutePath }
            }",
            "-D${COMPILER_PLUGINS.fullName}=${compilerPluginDependencies.files.joinToString(File.pathSeparator) { it.absolutePath }}".takeIf { !compilerPluginDependencies.isEmpty },
            testKind.orNull?.let { "-D${TEST_KIND.fullName}=$it" },
            "-D${TEAMCITY.fullName}=$teamcity",
            "-D${USE_PROVISIONED_XCODE.fullName}=$useProvisionedXcode",
            customCompilerDist.orNull?.let { "-D${CUSTOM_KOTLIN_NATIVE_HOME.fullName}=${it.asFile.absolutePath}" },
            testTarget.orNull?.let { "-D${TEST_TARGET.fullName}=$it" },
            executor?.let { "-D${TEST_EXECUTOR.fullName}=$it" },
            sdk?.let { "-D${CUSTOM_SDK.fullName}=$it" },
            expectedFailures.orNull?.let { "-D${EXPECTED_FAILURES.fullName}=$it" },
            testMode.orNull?.let { "-D${TEST_MODE.fullName}=$it" },
            compileOnly.orNull?.let { "-D${COMPILE_ONLY.fullName}=$it" },
            optimizationMode.orNull?.let { "-D${OPTIMIZATION_MODE.fullName}=$it" },
            useThreadStateChecker.orNull?.let { "-D${USE_THREAD_STATE_CHECKER.fullName}=$it" },
            gcType.orNull?.let { "-D${GC_TYPE.fullName}=$it" },
            binaryOptions.orNull?.let { "-D${BINARY_OPTIONS.fullName}=$it" },
            gcScheduler.orNull?.let { "-D${GC_SCHEDULER.fullName}=$it" },
            allocator.orNull?.let { "-D${ALLOCATOR.fullName}=$it" },
            pagedAllocator.orNull?.let { "-D${PAGED_ALLOCATOR.fullName}=$it" },
            cacheMode.orNull?.let { "-D${CACHE_MODE.fullName}=$it" },
            executionTimeout.orNull?.let { "-D${EXECUTION_TIMEOUT.fullName}=$it" },
            sanitizer.orNull?.let { "-D${SANITIZER.fullName}=$it" },
            sharedTestExecution.orNull?.let { "-D${SHARED_TEST_EXECUTION.fullName}=$it" },
            eagerGroupCreation.orNull?.let { "-D${EAGER_GROUP_CREATION.fullName}=$it" },
            xctestFramework.orNull?.let { "-D${XCTEST_FRAMEWORK.fullName}=$it" },
            "-D${CUSTOM_KLIBS.fullName}=${customKlibs.joinToString(File.pathSeparator) { it.absolutePath }}".takeIf { customKlibs.isNotEmpty() },
            if (minidumpAnalyzer.isEmpty) null else "-D${MINIDUMP_ANALYZER.fullName}=${minidumpAnalyzer.singleFile.absolutePath}",
            "-D${DEPEND_ON_PLATFORM_LIBS.fullName}=${dependOnPlatformLibs.get()}",
            compressedRefs.orNull?.let { "-D${COMPRESSED_REFS.fullName}=$it" },
            "-D${EXTERNAL_LIBRARIES_ROOTS.fullName}=${externalLibrariesRoots.joinToString(File.pathSeparator) { it.absolutePath }}",
        )
    }
}

private abstract class JdkVersionDependentFlagsProvider : CommandLineArgumentProvider {
    @get:Input
    abstract val jdkVersion: Property<JdkMajorVersion>

    @get:Input
    abstract val allowUnsafe: Property<Boolean>

    override fun asArguments() = buildList {
        val version = jdkVersion.get().majorVersion
        if (version >= 24) {
            // Allow JNI native access on JDK 24+ to suppress warnings (https://openjdk.org/jeps/472).
            // The same flag is needed for restricted FFM API (https://openjdk.org/jeps/454).
            add("--enable-native-access=ALL-UNNAMED")

            val unsafeMode = when {
                // The test task still relies on `sun.misc.Unsafe`.
                // Allow it to suppress warnings (https://openjdk.org/jeps/498).
                allowUnsafe.get() -> "allow"
                // `MemorySegmentMemoryAccess` is not used when running on versions earlier than JDK 25.
                version < 25 -> "allow"
                // `MemorySegmentMemoryAccess` is used. The task must not use `sun.misc.Unsafe`.
                // Deny that to make sure it doesn't.
                else -> "deny"
            }
            add("--sun-misc-unsafe-memory-access=$unsafeMode")
        }
    }
}

private fun ProviderFactory.testProperty(property: TestProperty) =
    gradleProperty(property.fullName).orElse(gradleProperty(property.shortName))

internal val Project.hasCustomSdkUnderTest: Boolean
    get() = providers.testProperty(CUSTOM_SDK).isPresent

internal fun Test.setNativeTestOptimizationMode(mode: String) {
    val args = jvmArgumentProviders.filterIsInstance<NativeArgsProvider>().single()
    args.optimizationMode.set(mode)
}

private fun ProviderFactory.nativeTestFile(root: File, property: TestProperty): Provider<File> =
    testProperty(property).map { path ->
        require(path.isNotBlank()) { "Specify a path for -P${property.shortName}." }
        root.resolve(path).normalize()
    }

private fun Project.useProvisionedXcode(): Boolean =
    HostManager.hostIsMac && kotlinBuildProperties.booleanProperty("kotlin.native.internalServer.wholeXcode", false).get()

private fun Project.hostXcodeConfiguration(): Configuration =
    configurations.findByName(HOST_XCODE_CONFIGURATION) ?: run {
        val hostXcode = dependencies.project(":kotlin-native:dependencies", "hostXcode")
        configurations.create(HOST_XCODE_CONFIGURATION) {
            isCanBeConsumed = false
            isCanBeResolved = true
            dependencies.add(hostXcode)
        }
    }

private const val HOST_XCODE_CONFIGURATION = "nativeTestHostXcode"

/**
 * @param taskName Name of Gradle task.
 * @param tag Optional JUnit test tag. See https://junit.org/junit5/docs/current/user-guide/#writing-tests-tagging-and-filtering
 * @param requirePlatformLibs Where platform KLIBs from the Kotlin/Native distribution are required for running this test.
 * @param customCompilerDependencies The [Configuration]s that provide additional JARs to be added to the compiler's classpath.
 * @param customTestDependencies The [Configuration]s that provide KLIBs to be added to Kotlin/Native compiler dependencies list
 *   along with Kotlin/Native stdlib KLIB and Kotlin/Native platform KLIBs (the latter only if [requirePlatformLibs] is `true`).
 * @param compilerPluginDependencies The [Configuration]s that provide compiler plugins to be enabled for the Kotlin/Native compiler
 *   for the duration of test execution.
 * @param allowParallelExecution if false, force junit to execute test sequentially
 */
@Suppress("UNCHECKED_CAST")
fun ProjectTestsExtension.nativeTestTask(
    taskName: String,
    tag: String? = null,
    requirePlatformLibs: Boolean = false,
    customCompilerDependencies: List<FileCollection> = emptyList(),
    customTestDependencies: List<FileCollection> = emptyList(),
    compilerPluginDependencies: List<FileCollection> = emptyList(),
    allowParallelExecution: Boolean = true,
    customCompilerDist: TaskProvider<Sync>? = null,
    maxHeapSize: Size = testMaxHeapSizeLarge, // Extra heap space for Kotlin/Native compiler.
    maxMetaspaceSize: Size = testDefaultMaxMetaspaceSize,
    allowUnsafe: Boolean = false,
    defineJDKEnvVariables: List<JdkMajorVersion> = emptyList(),
    enableGroupingTestEngine: Boolean = false,
    body: Test.() -> Unit = {},
): TaskProvider<Test> = testTask(
    taskName = taskName,
    maxHeapSize = maxHeapSize, // Extra heap space for Kotlin/Native compiler.
    maxMetaspaceSize = maxMetaspaceSize,
    // Using JDK 11 instead of JDK 8 (project default) makes some tests take 15-25% more time.
    // This seems to be caused by the fact that JDK 11 uses G1 GC by default, while JDK 8 uses Parallel GC.
    // Switch back to Parallel GC to mitigate the test execution time degradation:
    garbageCollector = GarbageCollector.Parallel,
    defineJDKEnvVariables = defineJDKEnvVariables,
    enableGroupingTestEngine = enableGroupingTestEngine,
    skipInLocalBuild = false,
) {
    val project = this@nativeTestTask.project
    val kotlinBuildProperties = project.kotlinBuildProperties

    group = "verification"

    if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
        if (!project.plugins.hasPlugin("test-inputs-check")) {
            workingDir = project.rootDir
        }

        // Use ARM64 JDK on ARM64 Mac as required by the K/N compiler.
        // See https://youtrack.jetbrains.com/issue/KTI-2421#focus=Comments-27-12231298.0-0.
        val defaultJdkVersion = DEFAULT_JAVA_LAUNCHER_FOR_TESTS

        val nativeTestJdkVersion = project.providers.testProperty(JDK_VERSION)
            .map { versionString ->
                val majorVersion = versionString.toIntOrNull()
                    ?: error("Invalid JDK version '$versionString'. Expected an integer (e.g., 11, 17, 21).")
                JdkMajorVersion.entries.find { it.majorVersion == majorVersion }
                    ?: error(
                        "Unsupported JDK major version: $majorVersion." +
                                "Supported versions: ${JdkMajorVersion.entries.joinToString { it.majorVersion.toString() }}"
                    )
            }
            .orElse(defaultJdkVersion)

        javaLauncher.set(nativeTestJdkVersion.flatMap { project.getToolchainLauncherFor(it) })

        jvmArgumentProviders.add(project.objects.newInstance<JdkVersionDependentFlagsProvider>().apply {
            this.jdkVersion.set(nativeTestJdkVersion)
            this.allowUnsafe.set(allowUnsafe)
        })

        // Another reason for switching back to Parallel GC is CLI tests:
        // some of them validate the compiler performance report.
        // The latter contains GC statistics, and the format varies per GC.
        // So using G1 GC makes those tests fail because they expect the format of Parallel GC statistics.

        // Effectively remove the limit for the amount of stack trace elements in Throwable.
        jvmArgs("-XX:MaxJavaStackTraceDepth=1000000")

        // Double the stack size. This is needed to compile some marginal tests with extra-deep IR tree, which requires a lot of stack frames
        // for visiting it. Example: codegen/box/strings/concatDynamicWithConstants.kt
        // Such tests are successfully compiled in old test infra with the default 1 MB stack just by accident. New test infra requires ~55
        // additional stack frames more compared to the old one because of another launcher, etc. and it turns out this is not enough.
        jvmArgs("-Xss2m")

        jvmArgumentProviders.add(project.objects.newInstance(NativeArgsProvider::class.java, requirePlatformLibs).apply {
            this.customCompilerDependencies.from(customCompilerDependencies)
            this.compilerPluginDependencies.from(compilerPluginDependencies)
            this.customTestDependencies.from(customTestDependencies)
            if (customCompilerDist != null) {
                this.customCompilerDist.fileProvider(customCompilerDist.map { it.destinationDir })
            }
        })

        val availableCpuCores: Int = if (allowParallelExecution) Runtime.getRuntime().availableProcessors() else 1
        if (!kotlinBuildProperties.isTeamcityBuild.get()
            && minOf(kotlinBuildProperties.junit5NumberOfThreadsForParallelExecution ?: 16, availableCpuCores) > 4
        ) {
            logger.info("$path JIT C2 compiler has been disabled")
            jvmArgs("-XX:TieredStopAtLevel=1") // Disable C2 if there are more than 4 CPUs at the host machine.
        }

        // Pass the current Gradle task name so test can use it in logging.
        environment("GRADLE_TASK_NAME", path)

        if (project.useProvisionedXcode()) {
            dependsOn(project.hostXcodeConfiguration())
            environment(
                "DEVELOPER_DIR",
                project.hostXcodeConfiguration().singleFile.resolve("Contents/Developer").absolutePath
            )
        }

        useJUnitPlatform {
            // Note: arbitrary JUnit tag expressions can be used in this property.
            // See https://junit.org/junit5/docs/current/user-guide/#running-tests-tag-expressions
            val globalTags = project.providers.gradleProperty("kotlin.native.tests.tags").orNull
            val testTags = when {
                tag == null -> globalTags
                globalTags == null -> tag
                else -> "($tag)&($globalTags)"
            }
            testTags?.let { includeTags(it) }
        }

        if (!allowParallelExecution) {
            systemProperty("junit.jupiter.execution.parallel.enabled", "false")
        }

        doFirst {
            logger.info(
                buildString {
                    appendLine("$path parallel test execution parameters:")
                    append("  Available CPU cores = $availableCpuCores")
                    systemProperties.filterKeys { it.startsWith("junit.jupiter") }.toSortedMap().forEach { (key, value) ->
                        append("\n  $key = $value")
                    }
                }
            )

            logger.info("$path task classpath: " + classpath.files.joinToString(File.pathSeparator))
        }
    } else
        doFirst {
            throw GradleException(
                """
                    Can't run task $path. The Kotlin/Native part of the project is currently disabled.
                    Make sure that "kotlin.native.enabled" is set to "true" in local.properties file, or is passed
                    as a Gradle command-line parameter via "-Pkotlin.native.enabled=true".
                """.trimIndent()
            )
        }

    // This environment variable is here for two reasons:
    // 1. It is also used for the cinterop tool itself. So it is good to have it here as well,
    //    just to make the tests match the production as closely as possible.
    // 2. It disables a certain machinery in libclang that is known to cause troubles.
    //    (see e.g. https://youtrack.jetbrains.com/issue/KT-61299 for more details).
    //    Strictly speaking, it is not necessary since we beat them by other means,
    //    but it is still nice to have it as a failsafe.
    environment("LIBCLANG_DISABLE_CRASH_RECOVERY" to "1")

    body()
} as TaskProvider<Test>

import JunitTag.Companion.excludeTags
import gradle.GradlePluginVariant
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.build.androidsdkprovisioner.ProvisioningType
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.AbstractKotlinCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.jetbrains.kotlin.gradle.testbase.GRADLE_VERSION_FILTER_PROPERTY
import org.jetbrains.kotlin.gradle.testbase.TestVersions
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.testFederation.Domain
import org.jetbrains.kotlin.testFederation.Domain.AnalysisApi
import org.jetbrains.kotlin.testFederation.Domain.BuildInfrastructure
import org.jetbrains.kotlin.testFederation.Domain.BuildToolsApi
import org.jetbrains.kotlin.testFederation.Domain.CommonBackend
import org.jetbrains.kotlin.testFederation.Domain.CompilerInfrastructure
import org.jetbrains.kotlin.testFederation.Domain.CompilerPlugins
import org.jetbrains.kotlin.testFederation.Domain.CoreLibs
import org.jetbrains.kotlin.testFederation.Domain.Frontend
import org.jetbrains.kotlin.testFederation.Domain.Js
import org.jetbrains.kotlin.testFederation.Domain.Jvm
import org.jetbrains.kotlin.testFederation.Domain.Native
import org.jetbrains.kotlin.testFederation.Domain.SwiftExport
import org.jetbrains.kotlin.testFederation.Domain.Wasm
import org.jetbrains.kotlin.testFederation.testFederation
import java.nio.file.Paths

plugins {
    // For src/integrationTestingVersions/TestVersions.kt sharing
    id("gradle-integration-tests-common-configuration") apply false
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("kgp-build-utils")
    id("android-sdk-provisioner")
    id("kotlin-git.gradle-build-conventions.file-leak-detector-downloader")
    id("kgp-jacoco-offline")
    `jvm-test-suite`
}


jvmToolchains {
    jdkVersion = JdkMajorVersion.JDK_17_0
    targetBytecodeVersion = JdkMajorVersion.JDK_17_0
    // The JVM toolchain is configured to version 17. However, that breaks buildscript
    // injection for tests that are run on JDK 8. This setup pins test bytecode to JDK 8
    // while still allowing the test infrastructure to use newer Java API (via jdkApiVersion).
    configureForSourceSet("test") {
        targetBytecodeVersion = JdkMajorVersion.JDK_1_8
        jdkApiVersion = jdkVersion
    }
}

kotlin {
    sourceSets.test.configure {
        kotlin.srcDir("src/integrationTestingVersions")
    }
    compilerOptions {
        optIn.addAll(
            "org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi",
            "org.jetbrains.kotlin.gradle.ComposeKotlinGradlePluginApi",
            "kotlin.io.path.ExperimentalPathApi",
        )
        // Avoid having to use JvmSerializableLambda in build script injections
        freeCompilerArgs.add("-Xlambdas=class")
    }
}

// the test compilation's output is injected into test project's build classpath for the buildscript injection
configureKotlinCompileTasksGradleCompatibility()
tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        // Required for minimal supported Gradle version, otherwise 'JvmNullOutSpilledCoroutineLocals' language feature breaks coroutines
        languageVersion = KotlinVersion.KOTLIN_2_1
        apiVersion = KotlinVersion.KOTLIN_2_1
    }
}

// Aligning compiler plugins, remove after bootstrap with fix for KT-81629 happens
val catalogs = extensions.getByType<VersionCatalogsExtension>()
val libsCatalog = catalogs.named("libs")
val kgpCompilerVersion = libsCatalog.findVersion("kotlin.for.gradle.plugins.compilation").get().requiredVersion
project.configurations.named(org.jetbrains.kotlin.gradle.plugin.PLUGIN_CLASSPATH_CONFIGURATION_NAME + "Test") {
    resolutionStrategy {
        eachDependency {
            if (this.requested.group == "org.jetbrains.kotlin") useVersion(kgpCompilerVersion)
        }
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        // The test sources use multi-dollar string templates. The feature is stable since 2.2, but
        // `gradle-plugin-published-compiler-dependency-configuration` pins this module to an older language
        // version, where the flag is still required. Passing it at 2.2 and above would be reported as
        // REDUNDANT_CLI_ARG, so add it only while the pinned language version is below 2.2.
        //
        // The argument itself is deprecated since 2.5.0 (the feature is on by default in every supported
        // language version), so it also has to have DEPRECATED_CLI_ARG suppressed for as long as it is needed.
        freeCompilerArgs.addAll(
            languageVersion.map { languageVersion ->
                if (languageVersion < @Suppress("DEPRECATION") KotlinVersion.KOTLIN_2_2) {
                    listOf("-Xmulti-dollar-interpolation", "-Xwarning-level=DEPRECATED_CLI_ARG:disabled")
                } else {
                    emptyList()
                }
            }
        )
    }
}


val configurationToBeConsumedInTests: MutableMap<String, Configuration> = mutableMapOf()

fun createConfigurationToBeConsumedInTests(name: String, dependencyProject: String) {
    configurationToBeConsumedInTests[name] = configurations.detachedConfiguration(
        dependencies.create(dependencies.project(dependencyProject))
    ).also { it.isTransitive = false }
}

createConfigurationToBeConsumedInTests("applePrivacyManifestPlugin", ":kotlin-privacy-manifests-plugin")
createConfigurationToBeConsumedInTests("sandboxPlugin", ":plugins:plugin-sandbox")
createConfigurationToBeConsumedInTests(
    "composeCompilerRuntimeTestUtils",
    ":plugins:compose-compiler-plugin:compiler-hosted:runtime-test-utils"
)

dependencies {
    testImplementation(testFixtures(project(":kotlin-gradle-plugin"))) {
        (this as ModuleDependency).isTransitive = false
    }
    testImplementation(project(":compiler:cli-base"))
    testImplementation(project(":kotlin-gradle-plugin"))
    testImplementation(project(":kotlin-allopen"))
    testImplementation(project(":kotlin-noarg"))
    testImplementation(project(":kotlin-power-assert"))
    testImplementation(project(":kotlin-sam-with-receiver"))
    testImplementation(project(":kotlin-assignment"))
    testImplementation(project(":atomicfu"))

    testImplementation(project(":kotlin-gradle-compiler-types"))
    testImplementation(project(":kotlin-gradle-plugin-idea"))
    testImplementation(testFixtures(project(":kotlin-gradle-plugin-idea")))
    testImplementation(project(":kotlin-gradle-plugin-idea-proto"))
    testImplementation(project(":kotlin-import-models"))
    // the IDE side of the Kotlin/JS browser debug session, used to drive the session in JsBrowserDebugSessionIT
    testImplementation(project(":kotlin-gradle-plugin-idea-browser-debug"))
    testImplementation(project(":gradle:kotlin-gradle-ecosystem-plugin"))
    testImplementation(project(":kotlin-gradle-statistics"))

    testImplementation(project(":kotlin-gradle-build-metrics"))
    testImplementation(project(":kotlin-tooling-metadata"))
    testImplementation(project(":kotlin-gradle-subplugin-example"))
    testImplementation(kotlinTest("junit5"))
    testImplementation(project(":kotlin-util-klib"))

    testImplementation(project(":native:kotlin-native-utils"))
    testImplementation(project(":native:kotlin-klib-commonizer-api"))

    testImplementation(project(":compiler:build-tools:kotlin-build-statistics"))
    testImplementation(project(":compiler:build-tools:kotlin-build-tools-api"))
    testImplementation(project(":kotlin-ic-event-report"))
    testRuntimeOnly(project(":compiler:build-tools:kotlin-build-tools-impl"))
    testImplementation(project(":kotlin-compiler-embeddable"))
    testRuntimeOnly(libs.org.tukaani.xz)
    testImplementation(intellijJDom())
    testImplementation(intellijPlatformUtil())
    testImplementation(project(":compiler:cli-base"))
    testImplementation(testFixtures(project(":compiler:test-infrastructure-utils.common")))
    // testCompileOnly dependency on non-shaded artifacts is needed for IDE support
    // testRuntimeOnly on shaded artifact is needed for running tests with shaded compiler
    testCompileOnly(project(":kotlin-gradle-plugin-test-utils-embeddable"))
    testRuntimeOnly(project(":kotlin-gradle-plugin-test-utils-embeddable")) { isTransitive = false }

    configurationToBeConsumedInTests.values.forEach {
        it.dependencies.all {
            testCompileOnly(this) { (this as ModuleDependency).isTransitive = false }
        }
    }

    // AGP classes for buildScriptInjection's
    testImplementation(libs.android.gradle.plugin.gradle.api) {
        overrideTargetJvmVersion(11)
        isTransitive = false
    }
    testImplementation(libs.android.gradle.plugin.gradle) {
        overrideTargetJvmVersion(11)
        isTransitive = false
    }
    testImplementation(libs.android.gradle.plugin.builder.model) {
        overrideTargetJvmVersion(11)
        isTransitive = false
    }

    testImplementation(project(path = ":examples:annotation-processor-example"))
    testImplementation(kotlinStdlib("jdk8"))
    testImplementation(project(":kotlin-parcelize-compiler"))
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.ktor.client.cio)
    testImplementation(libs.ktor.server.core)
    testImplementation(libs.ktor.server.cio)

    testImplementation(gradleApi())
    testImplementation(gradleKotlinDsl())
    testImplementation(gradleTestKit())
    testImplementation(commonDependency("com.google.code.gson:gson"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(libs.junit.jupiter.params)
    testImplementation(libs.oshi.core)

    testCompileOnly(libs.intellij.asm)

    testImplementation(project(":compose-compiler-gradle-plugin"))
}

tasks.register<Delete>("cleanTestKitCache") {
    group = "Build"
    description = "Deletes temporary Gradle TestKit cache"

    delete(layout.buildDirectory.dir("testKitCache"))
    delete(layout.buildDirectory.dir("kgpTestInfra"))
}

val parcelizeRuntimeKmpPublication =
    ":plugins:parcelize:parcelize-runtime:publishKotlinMultiplatformPublicationToMavenLocal"

val parcelizeRuntimeNativePublications = listOf(
    "IosX64", "AndroidNativeArm32", "AndroidNativeArm64", "AndroidNativeX86", "AndroidNativeX64",
).map { ":plugins:parcelize:parcelize-runtime:publish${it}PublicationToMavenLocal" }

val cleanUserHomeKonanDir = tasks.register("cleanUserHomeKonanDir", Delete::class) {
    description = "Only runs on CI. " +
            "Deletes ~/.konan dir before tests, to ensure that no test inadvertently creates this directory during execution."

    val isTeamCityBuild = project.kotlinBuildProperties.isTeamcityBuild
    onlyIf("Build is running on TeamCity") { isTeamCityBuild.get() }

    val userHomeKonanDir = Paths.get("${System.getProperty("user.home")}/.konan")
    delete(userHomeKonanDir)

    // Publishing KMP metadata and Native variants may use ~/.konan.
    // Clean afterward so failures only report default-home usage by the tests themselves.
    mustRunAfter(parcelizeRuntimeKmpPublication)
    mustRunAfter(parcelizeRuntimeNativePublications)

    doLast {
        logger.info("Default .konan directory user's home has been deleted: $userHomeKonanDir")
    }
}

fun Test.applyKotlinNativeConfiguration() {
    // This directory is used as a shared konan cache across IT runs
    systemProperty(
        "konanDataDirForIntegrationTests",
        project.rootDir
            .resolve(".kotlin")
            .resolve("konan-for-gradle-tests").absolutePath
    )

    // Install K/N into Maven Local for local test runs with enabled K/N
    if (project.kotlinBuildProperties.isKotlinNativeEnabled.get() && !project.kotlinBuildProperties.isTeamcityBuild.get()) {
        dependsOn(":kotlin-native:install")
        // This is the version that K/N bundle is assumed to be published with
        systemProperties["kotlinNativeVersion"] = project.kotlinBuildProperties.defaultSnapshotVersion.orNull
    }

    val kotlinNativeVersionForTestRuns = project.kotlinBuildProperties.stringProperty("kotlinNativeVersionForGradleIT").orNull
    // FIXME: Remove reading system property once the TC build script starts passing the gradle property
        ?: System.getProperty("kotlinNativeVersionForGradleIT")
    // This version is passed by TC build for runs with snapshot KN
    kotlinNativeVersionForTestRuns?.let {
        systemProperty("kotlinNativeVersion", it)
    }
}

val KGP_TEST_TASKS_GROUP = "Kotlin Gradle Plugin Verification"

val memoryPerGradleTestWorkerMb = 6000
val maxParallelTestForks =
    (totalMaxMemoryForTestsMb / memoryPerGradleTestWorkerMb).coerceIn(1, Runtime.getRuntime().availableProcessors())

val gradleVersions = TestVersions.Gradle.entries.map { it.version }.distinct()

// Keep in sync with testTags.kt
enum class JunitTag(
    val parent: JunitTag? = null,
    /**
     * Whether this tag should be included in the grouped-by-Gradle-version TeamCity tests.
     *
     * Tags must be excluded from the batch tests if:
     * - Their parent is included (e.g. `WasmKGP` already runs the child tags).
     * - They are run with specialised TC config (e.g. Swift tags).
     */
    val includeInBatchedGradleVersionTests: Boolean = parent == null,

    val maxParallelForks: Int = 0,

    /**
     * Create separate tasks when @NightlyTest annotation is used.
     */
    val nightlyTestSeparateTasks: Boolean = false,
) {
    JvmKGP,
    DaemonsKGP(maxParallelForks = 1),
    JsKGP,
    JsBrowserKGP,
    WasmKGP,
    WasmJsKGP(parent = WasmKGP),
    WasmWasiKGP(parent = WasmKGP),
    NativeKGP,
    MppKGP,
    AndroidKGP(nightlyTestSeparateTasks = true),
    OtherKGP,
    SwiftExportKGP(includeInBatchedGradleVersionTests = false),
    SwiftPMImportKGP(includeInBatchedGradleVersionTests = false);

    /** This tag, its [parent], and its children. */
    val relatedTags: Set<JunitTag>
        get() = setOfNotNull(this, parent) + entries.filter { it.parent == this }

    /** Everything except [relatedTags], used to avoid re-running the same tests multiple times in different tasks. */
    val excludedTags: Set<JunitTag>
        get() = entries subtract relatedTags

    companion object {
        fun JUnitPlatformOptions.excludeTags(tags: Collection<JunitTag>) {
            excludeTags(*tags.map { it.name }.toTypedArray())
        }
    }
}

val JunitTag.contractedDomains: List<Domain>
    get() = when (this) {
        JunitTag.JvmKGP -> listOf(BuildToolsApi, CompilerInfrastructure, CoreLibs, Frontend)
        JunitTag.DaemonsKGP -> listOf(BuildToolsApi, CompilerInfrastructure, Native)
        JunitTag.JsKGP -> listOf(BuildToolsApi, CommonBackend, Js)
        JunitTag.JsBrowserKGP -> emptyList()
        JunitTag.WasmKGP, JunitTag.WasmJsKGP -> listOf(BuildToolsApi, Wasm)
        JunitTag.WasmWasiKGP -> listOf(Wasm)
        JunitTag.NativeKGP -> listOf(CompilerInfrastructure, CompilerPlugins, Frontend, Native)
        JunitTag.MppKGP -> listOf(
            BuildInfrastructure, BuildToolsApi, CommonBackend, CompilerInfrastructure,
            CompilerPlugins, CoreLibs, Frontend, Js, Jvm, Native, Wasm,
        )
        JunitTag.AndroidKGP -> listOf(BuildToolsApi, CompilerPlugins, CoreLibs, Frontend, Jvm)
        JunitTag.OtherKGP -> listOf(AnalysisApi, BuildToolsApi, CompilerInfrastructure, CompilerPlugins, Frontend)
        JunitTag.SwiftExportKGP -> listOf(SwiftExport)
        JunitTag.SwiftPMImportKGP -> listOf(Native)
    }

val Collection<JunitTag>.contractedDomains: List<Domain>
    get() = flatMap { it.contractedDomains }.distinct()

if (project.kotlinBuildProperties.isTeamcityBuild.get()) {
    val junitTags = JunitTag.entries.filter { it.includeInBatchedGradleVersionTests }
    val gradleVersionTaskGroup = "Kotlin Gradle Plugin Verification grouped by Gradle version"

    val nightlyJunitTags = setOf(JunitTag.SwiftExportKGP, JunitTag.SwiftPMImportKGP, JunitTag.JsBrowserKGP)
    /*
    Quality gate 'master' (see ':gradlePluginIntegrationMasterTest'):
    'JsBrowserKGP' tests require a browser environment and are part of the 'nightly' quality gate
    (see ':kotlin-gradle-plugin-integration-tests:kgpJsBrowserTestsGroupedByGradleVersion')
     */
    val masterJunitTags = JunitTag.entries - nightlyJunitTags

    val testsGroupedByGradleVersionMaster = tasks.register("testsGroupedByGradleVersion_master") {
        group = gradleVersionTaskGroup
        description = "Runs all tests for Kotlin Gradle plugins of the 'master' quality gate against all supported Gradle versions"
    }

    val testsGroupedByGradleVersionNightly = tasks.register("testsGroupedByGradleVersion_nightly") {
        group = gradleVersionTaskGroup
        description = "Runs all tests for Kotlin Gradle plugins of the 'nightly' quality gate against all supported Gradle versions"
    }

    gradleVersions.forEach { gradleVersion ->
        val testForGradleVersionMaster = tasks.register<Test>("testsForGradle_${gradleVersion.replace(".", "_")}_master") {
            description = "Runs all tests for Kotlin Gradle plugins of the 'master' quality gate against Gradle $gradleVersion"
            useJUnitPlatform {
                includeTags(*masterJunitTags.map { it.name }.toTypedArray())
            }
            testFederation {
                contractTestsFor(masterJunitTags.contractedDomains)
            }
        }

        val testForGradleVersionNightly = tasks.register<Test>("testsForGradle_${gradleVersion.replace(".", "_")}_nightly") {
            description = "Runs all tests for Kotlin Gradle plugins of the 'nightly' quality gate against Gradle $gradleVersion"
            useJUnitPlatform {
                includeTags(*(masterJunitTags + nightlyJunitTags).map { it.name }.toTypedArray())
            }
            testFederation {
                contractTestsFor((masterJunitTags + nightlyJunitTags).contractedDomains)
            }
        }

        listOf(testForGradleVersionMaster, testForGradleVersionNightly).forEach { task ->
            task.configure {
                group = gradleVersionTaskGroup
                maxParallelForks = maxParallelTestForks

                classpath = sourceSets["test"].runtimeClasspath
                testClassesDirs = sourceSets["test"].output.classesDirs
                systemProperty(GRADLE_VERSION_FILTER_PROPERTY, gradleVersion)
                systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")

                applyIntegrationTestConfiguration()
            }
        }

        testsGroupedByGradleVersionMaster.configure {
            dependsOn(testForGradleVersionMaster)
        }

        testsGroupedByGradleVersionNightly.configure {
            dependsOn(testForGradleVersionNightly)
        }
    }

    junitTags.forEach { junitTag ->
        val taskPrefix = "kgp${junitTag.name.substringBefore("KGP")}"

        fun registerTestForGradleTestTask(junitTag: JunitTag, gradleVersion: String, isNightly: Boolean): TaskProvider<Test> {
            if (isNightly) {
                check(junitTag.nightlyTestSeparateTasks) {
                    "Nightly tests for ${junitTag.name} should have the nightlyTestSeparateTasks flag set"
                }
            }

            val nightlyTaskPostfix = if (isNightly) "_Nightly" else ""
            val testsForGradleNameTaskName = "${taskPrefix}TestsForGradle_${gradleVersion.replace(".", "_")}$nightlyTaskPostfix"
            return tasks.register<Test>(testsForGradleNameTaskName) {
                group = gradleVersionTaskGroup
                description = if (isNightly) {
                    "Runs all nightly tests for Kotlin Gradle plugins against Gradle $gradleVersion"
                } else {
                    "Runs all non-nightly tests for Kotlin Gradle plugins against Gradle $gradleVersion"
                }
                maxParallelForks = if (junitTag.maxParallelForks > 0) junitTag.maxParallelForks else maxParallelTestForks

                classpath = sourceSets["test"].runtimeClasspath
                testClassesDirs = sourceSets["test"].output.classesDirs
                systemProperty(GRADLE_VERSION_FILTER_PROPERTY, gradleVersion)
                systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")

                useJUnitPlatform {
                    includeTags(junitTag.name)
                    excludeTags(junitTag.excludedTags)

                    if (isNightly) {
                        excludeTags("!nightly")
                    } else {
                        if (junitTag.nightlyTestSeparateTasks) {
                            // Do not exclude the tag while nightlyTestSeparateTasks=false intentionally.
                            // Once the @NightlyTest is used for the first time, make it an explicit that setup is needed.
                            // See @NightlyTest for details.
                            excludeTags("nightly")
                        }
                    }
                }
                testFederation {
                    contractTestsFor(junitTag.contractedDomains)
                }

                applyIntegrationTestConfiguration()
            }
        }

        val tasksByGradleVersion: List<TaskProvider<Test>> = gradleVersions.map { gradleVersion ->
            registerTestForGradleTestTask(junitTag, gradleVersion, isNightly = false)
        }
        tasks.register("${taskPrefix}TestsGroupedByGradleVersion") {
            description = "Tests for ${junitTag.name} grouped by Gradle version"
            group = gradleVersionTaskGroup
            dependsOn(tasksByGradleVersion)
        }

        if (junitTag.nightlyTestSeparateTasks) {
            val tasksByGradleVersionNightly: List<TaskProvider<Test>> = gradleVersions.map { gradleVersion ->
                registerTestForGradleTestTask(junitTag, gradleVersion, isNightly = true)
            }
            tasks.register("${taskPrefix}TestsGroupedByGradleVersionNightly") {
                description = "Nightly tests for ${junitTag.name} grouped by Gradle version"
                group = gradleVersionTaskGroup
                dependsOn(tasksByGradleVersionNightly)
            }
        }
    }
}

if (!project.kotlinBuildProperties.hideExtraTestTasksInGradleIntegrationTests.get()) {
    tasks.register<Test>("kgpAllParallelTests") {
        group = KGP_TEST_TASKS_GROUP
        description = "Runs all tests for Kotlin Gradle plugins except daemon ones"
        maxParallelForks = maxParallelTestForks

        classpath = sourceSets["test"].runtimeClasspath
        testClassesDirs = sourceSets["test"].output.classesDirs
        useJUnitPlatform {
            excludeTags(JunitTag.DaemonsKGP.name)
            useJUnitPlatform { excludeTags("nightly") }
        }
        testFederation {
            contractTestsFor((JunitTag.entries - JunitTag.DaemonsKGP).contractedDomains)
        }

        applyIntegrationTestConfiguration()
    }
}

class TaskConfiguration(
    val description: String,
    val taskName: String,
    val junitTag: JunitTag,
    val maxParallelForks: Int,
    val gradleVersionFilter: TestVersions.Gradle?,
)

fun JunitTag.taskConfiguration(
    description: String,
    taskName: String,
    maxParallelForks: Int = maxParallelTestForks,
    gradleVersionFilter: TestVersions.Gradle? = null,
) = TaskConfiguration(description, taskName, this, maxParallelForks, gradleVersionFilter)

fun registerTestTask(junitTask: TaskConfiguration) = tasks.register<Test>(junitTask.taskName) {
    group = KGP_TEST_TASKS_GROUP
    description = junitTask.description
    maxParallelForks = junitTask.maxParallelForks

    junitTask.gradleVersionFilter?.let {
        systemProperty(GRADLE_VERSION_FILTER_PROPERTY, it.version)
    }

    useJUnitPlatform {
        includeTags(junitTask.junitTag.name)
        excludeTags(junitTask.junitTag.excludedTags)
    }

    applyIntegrationTestConfiguration()

    testFederation {
        contractTestsFor(junitTask.junitTag.contractedDomains)
    }
}

if (!project.kotlinBuildProperties.hideExtraTestTasksInGradleIntegrationTests.get()) {
    val perTagJunitTasks = JunitTag.entries.map { junitTag ->
        when (junitTag) {
            JunitTag.JvmKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/JVM part of Gradle plugin",
                "kgpJvmTests",
            )
            JunitTag.SwiftExportKGP -> junitTag.taskConfiguration(
                "Run Swift Export Kotlin Gradle plugin tests",
                "kgpSwiftExportTests",
            )
            JunitTag.SwiftPMImportKGP -> junitTag.taskConfiguration(
                "Run SwiftPM import Kotlin Gradle plugin tests",
                "kgpSwiftPMImportTests",
            )
            JunitTag.JsKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/JS part of Gradle plugin",
                "kgpJsTests",
            )

            JunitTag.JsBrowserKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/JS part of Gradle plugin",
                "kgpJsBrowserTests",
            )
            JunitTag.WasmKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/Wasm part of Gradle plugin, including wasmJs and wasmWasi tests",
                "kgpWasmTests",
            )
            JunitTag.WasmJsKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/Wasm part of Gradle plugin covering the wasmJs target",
                "kgpWasmJsTests",
            )
            JunitTag.WasmWasiKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/Wasm part of Gradle plugin covering the wasmWasi target",
                "kgpWasmWasiTests",
            )
            JunitTag.NativeKGP -> junitTag.taskConfiguration(
                "Run tests for Kotlin/Native part of Gradle plugin",
                "kgpNativeTests",
            )
            JunitTag.MppKGP -> junitTag.taskConfiguration(
                "Run Multiplatform Kotlin Gradle plugin tests",
                "kgpMppTests",
            )
            JunitTag.AndroidKGP -> junitTag.taskConfiguration(
                "Run Android Kotlin Gradle plugin tests",
                "kgpAndroidTests",
            )
            JunitTag.OtherKGP -> junitTag.taskConfiguration(
                "Run tests for all support plugins, such as kapt, allopen, etc",
                "kgpOtherTests",
            )
            JunitTag.DaemonsKGP -> junitTag.taskConfiguration(
                "Run only Gradle and Kotlin daemon tests for Kotlin Gradle Plugin",
                "kgpDaemonTests",
                maxParallelForks = 1,
            )
        }
    }.associateWith(::registerTestTask)

    tasks.named<Task>("check") {
        // Tests of child tags are already run by the parent tag task
        dependsOn(perTagJunitTasks.filterKeys { it.junitTag.parent == null }.values)
    }

    registerTestTask(
        JunitTag.SwiftPMImportKGP.taskConfiguration(
            description = "Run SwiftPM import tests with the maximum supported Gradle version",
            taskName = "kgpSwiftPMImportTestsWithMaxGradleVersion",
            gradleVersionFilter = TestVersions.Gradle.MAX_SUPPORTED,
        )
    )
}

excludeGradleEmbeddedStdlibFromTestTasksRuntimeClasspath()

if (!project.kotlinBuildProperties.hideExtraTestTasksInGradleIntegrationTests.get()) {
    registerKgpTestCoverageDataVariant(
        configurationName = "integrationTestCoverageDataElements",
        suiteName = "integrationTest",
        execFile = layout.buildDirectory.file("jacoco/coverage.exec"),
        testTask = tasks.named("kgpAllParallelTests"),
    )
}

val kgpTestingUtilities = configurations.detachedConfiguration(
    dependencies.create(dependencies.testFixtures(dependencies.project(":kotlin-gradle-plugin")))
).also {
    // We don't want to influence target build script's classpath; only take the test fixtures jar
    it.isTransitive = false
}

val buildScriptInjectionsJar = tasks.register<Jar>("buildScriptInjectionsJar") {
    description = "Packages test classes into a JAR for build script injections (see `testGradleBuildInjection.kt`)."
    // A JAR is better than the classes dirs.
    // Using classes dirs means Gradle spends 2+ seconds resolving buildscript classpath on every build that uses build script injection.
    from(kotlin.target.compilations.named("test").map { it.output.classesDirs })
    destinationDirectory.set(temporaryDir)
    archiveBaseName.set("test-classes")
}

/**
 * Configures this test task to run the KGP integration tests of the default 'test' suite: the IT runtime
 * classpath, the dependencies on the KGP installations, the system properties expected by the tests, and
 * so on.
 *
 * Used by the 'test' task of the default suite (see the `testing` block below) and by the other tasks
 * that run the same tests: `kgpAllParallelTests`, the per-tag `kgp*Tests` tasks, and the TeamCity
 * tasks. Test tasks of other suites, such as 'archTest', are not integration test tasks and must not
 * be configured this way.
 */
fun Test.applyIntegrationTestConfiguration() {
    shardTestsByMethod(kotlinBuildProperties.booleanProperty("kotlin.test.gradle.it.shardByMethod", false).get())

    systemProperty(
        "kotlin.test.update.test.data",
        kotlinBuildProperties.booleanProperty("kotlin.test.update.test.data", false).get(),
    )

    // Disable KONAN_DATA_DIR env variable for all integration tests
    // because we are using `konan.data.dir` gradle property instead
    environment.remove("KONAN_DATA_DIR")
    applyKotlinNativeConfiguration()

    val noTestProperty = project.providers.gradleProperty("noTest")
    onlyIf { !noTestProperty.isPresent }

    classpath = sourceSets["test"].runtimeClasspath
    testClassesDirs = sourceSets["test"].output.classesDirs

    /**
     * Gradle needs these opens to serialize CC and adds them implicitly:
     * - https://github.com/gradle/gradle/blob/2c7035c5fc5c18c044d2de45764f88ada143e4a7/platforms/core-runtime/base-services/src/main/java/org/gradle/internal/jvm/JpmsConfiguration.java#L41
     * - https://github.com/gradle/gradle/blob/2c7035c5fc5c18c044d2de45764f88ada143e4a7/platforms/core-runtime/client-services/src/main/java/org/gradle/launcher/daemon/client/DefaultDaemonStarter.java#L142
     *
     * Since runs withDebug will happen in-process, add these to make sure IT that run with CC are debuggable
     */
    jvmArgs(
        "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang.invoke=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "--add-opens", "java.base/java.net=ALL-UNNAMED",
        "--add-opens", "java.base/java.util.concurrent.atomic=ALL-UNNAMED",
    )

    // Keep in sync with the default value for [enableGradleDaemonMemoryLimitInMb] in testDsl.kt for runs withDebug to not OOM
    maxHeapSize = testMaxHeapSizeSmall.toJvmArg()

    dependsOn(":kotlin-gradle-plugin:validatePlugins")
    dependsOnKotlinGradlePluginInstall()
    // Publish only the Parcelize runtime variants consumed by the selected tests.
    dependsOn(parcelizeRuntimeKmpPublication)
    dependsOn(":plugins:parcelize:parcelize-runtime:publishJvmPublicationToMavenLocal")
    dependsOn(":plugins:parcelize:parcelize-runtime:publishAndroidPublicationToMavenLocal")
    dependsOn(":plugins:parcelize:parcelize-runtime:publishJsPublicationToMavenLocal")
    if (HostManager.hostIsMac && (name == "test" || name == "kgpAllParallelTests" || name.startsWith("kgpNativeTests"))) {
        dependsOn(parcelizeRuntimeNativePublications)
    }
    dependsOn(":gradle:android-test-fixes:install")
    dependsOn(":gradle:gradle-warnings-detector:install")
    dependsOn(":gradle:kotlin-compiler-args-properties:install")
    dependsOn(":examples:annotation-processor-example:install")
    dependsOn(":kotlin-dom-api-compat:install")
    dependsOn(cleanUserHomeKonanDir)
    configurationToBeConsumedInTests.values.forEach {
        dependsOn(it)
    }

    systemProperty("kotlinVersion", kotlinBuildProperties.kotlinVersion.get())
    systemProperty("runnerGradleVersion", gradle.gradleVersion)
    systemProperty("composeVersion", composeRuntimeSnapshot.versions.runtime.version.get())
    systemProperty("composeSnapshotId", composeRuntimeSnapshot.versions.snapshot.id.get())

    val classpathVariables = configurationToBeConsumedInTests
        .mapKeys { (configurationName, _) -> "${configurationName}Classpath" }
        .mapValues { (_, configuration) -> provider { configuration.files.joinToString(":") } }

    doFirst {
        for ((variableName, classpath) in classpathVariables) {
            systemProperty(
                variableName,
                classpath.get(),
            )
        }
    }

    // Add kotlin.gradle.autoDebugIT=false to local.properties to opt out of implicit withDebug when debugging the tests in IDE
    val autoDebugIT = kotlinBuildProperties.booleanProperty("kotlin.gradle.autoDebugIT", true).get()
    if (autoDebugIT) {
        systemProperty("kotlin.gradle.autoDebugIT", autoDebugIT)
    }

    val runAllIntegrationTestsOnMacos = kotlinBuildProperties.booleanProperty("runAllIntegrationTestsOnMacos", false).get()
    if (runAllIntegrationTestsOnMacos) {
        systemProperty("runAllIntegrationTestsOnMacos", runAllIntegrationTestsOnMacos)
    }

    val installCocoapods = project.findProperty("installCocoapods") as String?
    if (installCocoapods != null) {
        systemProperty("installCocoapods", installCocoapods)
    }

    systemProperty(
        "kotlin.gradle.maximumSupportedGradleVariant.artifactSuffix",
        GradlePluginVariant.MAXIMUM_SUPPORTED_GRADLE_VARIANT.sourceSetName,
    )

    // Gradle 8.10 requires running on at least JDK 17
    javaLauncher.value(project.getToolchainLauncherFor(JdkMajorVersion.JDK_17_0)).disallowChanges()

    val jdk8Provider = project.getToolchainJdkHomeFor(JdkMajorVersion.JDK_1_8)
    val jdk11Provider = project.getToolchainJdkHomeFor(JdkMajorVersion.JDK_11_0)
    val jdk17Provider = project.getToolchainJdkHomeFor(JdkMajorVersion.JDK_17_0)
    val jdk21Provider = project.getToolchainJdkHomeFor(JdkMajorVersion.JDK_21_0)
    val mavenLocalRepo = project.providers.systemProperty("maven.repo.local").orNull

    // This is a classpath that the injections will see
    val buildScriptInjectionsClasspath = files(
        kgpTestingUtilities,
        buildScriptInjectionsJar,
    )
    inputs.files(buildScriptInjectionsClasspath)
        .withPropertyName("buildScriptInjectionsClasspath")
        .withNormalizer(ClasspathNormalizer::class.java)
    doFirst {
        systemProperty("buildScriptInjectionsClasspath", buildScriptInjectionsClasspath.joinToString(":"))
    }

    val testKitBuildCacheDirectory = layout.buildDirectory.dir("testKitCache/caches/build-cache-1")

    // Query required JDKs paths only on execution phase to avoid triggering auto-download on project configuration phase.
    // Names should follow "jdk\\d+Home" regex where number is a major JDK version.
    // On any change 'jdkHelpers.kt' should be updated as well.
    doFirst {
        systemProperty("jdk8Home", jdk8Provider.get())
        systemProperty("jdk11Home", jdk11Provider.get())
        systemProperty("jdk17Home", jdk17Provider.get())
        systemProperty("jdk21Home", jdk21Provider.get())
        if (mavenLocalRepo != null) {
            systemProperty("maven.repo.local", mavenLocalRepo)
        }

        /*
        Ensure that each test starts run starts with a fresh build-cache directory to ensure
        that tests can assert that a first build is 'executed' and a second build is 'from-cache'.
        Not cleaning this directory before launching the tests may result in a test being green for the first
        time, but then tripping the 'task is executed' assertion in subsequent runs
        */
        testKitBuildCacheDirectory.get().asFile.deleteRecursively()
    }

    androidSdkProvisioner {
        provideToThisTaskAsSystemProperty(ProvisioningType.SDK)
    }

    jvmArgumentProviders.add(fileLeakDetectorDownloader.argProvider)

    useJUnitPlatform {
        includeEngines("junit-jupiter")
    }

    // Prevents JUnit from deleting temp directories for tests that failed - useful for inspecting reports generated by Gradle TestKit
    // (e.g. .../configuration-cache-report.html) during test runs.
    systemProperty("junit.jupiter.tempdir.cleanup.mode.default", "on_success")

    // Prevent a single hanging tests from blocking CI agents for hours by providing a 10-minute default timeout
    systemProperty("junit.jupiter.execution.timeout.default", "10m")

    testLogging {
        // set options for log level LIFECYCLE
        events("started", "passed", "skipped", "failed", "standardOut")
        showExceptions = true
        exceptionFormat = TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true

        // set options for log level DEBUG and INFO
        debug {
            events("started", "passed", "skipped", "failed", "standardOut", "standardError")
            exceptionFormat = TestExceptionFormat.FULL
        }
        info.events = debug.events
        info.exceptionFormat = debug.exceptionFormat

        addTestListener(object : TestListener {
            override fun afterSuite(desc: TestDescriptor, result: TestResult) {
                if (desc.parent == null) { // will match the outermost suite
                    val output =
                        "Results: ${result.resultType} (${result.testCount} tests, ${result.successfulTestCount} successes, ${result.failedTestCount} failures, ${result.skippedTestCount} skipped)"
                    val startItem = "|  "
                    val endItem = "  |"
                    val repeatLength = startItem.length + output.length + endItem.length
                    println("\n" + ("-".repeat(repeatLength)) + "\n" + startItem + output + endItem + "\n" + ("-".repeat(repeatLength)))
                }
            }

            override fun beforeSuite(suite: TestDescriptor) {}
            override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {}
            override fun beforeTest(testDescriptor: TestDescriptor) {}
        })
    }
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            // Only the default suite's compilation: other suites (e.g. archTest) don't have KGP on their classpath, and
            // friendPaths is an @Input filtered by file existence, so applying it there makes the build cache key unstable.
            val suiteSourceSet = sources
            project.tasks.named(suiteSourceSet.getCompileTaskName("kotlin"), AbstractKotlinCompile::class.java).configure {
                friendPaths.from(
                    project.configurations.named(suiteSourceSet.compileClasspathConfigurationName).map { configuration ->
                        configuration.incoming.artifacts.artifacts.filter { artifact ->
                            (artifact.id.componentIdentifier as? ProjectComponentIdentifier)?.projectPath == ":kotlin-gradle-plugin" ||
                                    (artifact.id.componentIdentifier as? ProjectComponentIdentifier)?.projectPath == ":gradle:kotlin-gradle-ecosystem-plugin"
                        }.also { assert(it.isNotEmpty()) }.map { artifact ->
                            artifact.file
                        }
                    }
                )
            }

            targets.configureEach {
                testTask.configure {
                    applyIntegrationTestConfiguration()
                    testFederation {
                        contractTestsFor(JunitTag.entries.contractedDomains)
                    }

                    if (!project.kotlinBuildProperties.hideExtraTestTasksInGradleIntegrationTests.get()) {
                        // Disabling test task as it does nothing
                        enabled = false
                        group = null
                        description = "Disabled - use KGP specific tasks in the '$KGP_TEST_TASKS_GROUP' group instead."
                    }
                }
            }
        }

        register<JvmTestSuite>("archTest") {
            useJUnitJupiter()

            dependencies {
                compileOnly(project(":kotlin-gradle-plugin-annotations")) // required for the opt-in markers configured for all compilations
                implementation(libs.archunit)
                implementation(project(":kotlin-gradle-plugin-arch-test-utils"))
                implementation("org.jetbrains.kotlin:kotlin-test-junit5")
                implementation(libs.junit.jupiter.api)
                implementation(libs.junit.jupiter.params)
            }

            targets.configureEach {
                testTask.configure {
                    shouldRunAfter(project.tasks.named("test"))
                    javaLauncher.convention(project.getToolchainLauncherFor(JdkMajorVersion.JDK_17_0))
                    configureArchUnit(
                        task = this,
                        sources = files(project.sourceSets.test.map { it.output.classesDirs }),
                    )
                }
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.named("archTest"))
}

import TestLifecycleTask.QualityGate
import org.gradle.crypto.checksum.Checksum
import org.gradle.plugins.ide.idea.model.IdeaModel
import org.jetbrains.kotlin.gradle.targets.js.npm.LockFileMismatchReport
import org.jetbrains.kotlin.gradle.targets.js.npm.LockStoreTask
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmExtension
import org.jetbrains.kotlin.gradle.targets.wasm.npm.WasmNpmExtension
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSetupSharedNpmProjectTask
import org.jetbrains.kotlin.testFederation.PlanTestFederationTask
import org.jetbrains.kotlin.testFederation.TestFederationInferAffectedDomainsTask

buildscript {
    /**
     * Global Security Fixes for Common Dependencies
     *
     * Enforces minimum secure versions for commonly used libraries across all subprojects.
     * These overrides address known vulnerabilities in transitive dependencies that might
     * be pulled in by various subprojects.
     *
     * Affected Libraries:
     * └── org.apache.commons
     *     ├── commons-compress:* → 1.27.1
     *     ├── commons-io:* → 2.18.0
     *     └── commons-lang3:* → 3.18.0
     *
     * Mitigated Vulnerabilities:
     * 1. Commons Compress
     *    - CVE-2024-26308: Potential security vulnerability
     *    - CVE-2024-25710: Input validation weakness
     *    - CVE-2023-42503: Potential code execution risk
     *
     * 2. Commons IO
     *    - CVE-2024-26308: Security vulnerability
     *    - CVE-2023-42503: Input processing risk
     *
     * 3. Commons Lang
     *    - CVE-2025-48924: Uncontrolled Recursion vulnerability
     */
    configurations.all {
        resolutionStrategy.eachDependency {
            // Apache Commons libraries
            if (requested.group == "org.apache.commons" && requested.name == "commons-compress") {
                useVersion(libs.versions.commons.compress.get())
                because("CVE-2024-26308, CVE-2024-25710, CVE-2023-42503")
            }
            if (requested.group == "commons-io" && requested.name == "commons-io") {
                useVersion(libs.versions.commons.io.get())
                because("CVE-2024-26308, CVE-2023-42503")
            }
            if (requested.group == "org.apache.commons" && requested.name == "commons-lang3") {
                useVersion(libs.versions.commons.lang.get())
                because("CVE-2025-48924")
            }
        }
    }
}

plugins {
    base
    idea
    alias(libs.plugins.jetbrains.ideaExt)
    id("build-time-report")
    id("modularized-test-configurations")
    id("resolve-dependencies")
    alias(libs.plugins.gradle.crypto.checksum)
    alias(libs.plugins.kotlinx.bcv) apply false
    id("signing-convention")
    id("org.jetbrains.kotlin.jvm") apply false
    id("org.jetbrains.kotlin.plugin.serialization") apply false
    if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
        id("kotlin.native.build-tools-conventions") apply false
    }
    `jvm-toolchains`
    alias(libs.plugins.gradle.node) apply false
    id("gradle-plugins-documentation") apply false
    id("build-health-convention")
    id("project-tests-convention") apply false
    id("test-federation-convention") apply false
    id("nodejs-configuration") apply false
    id("d8-root-configuration")
}

val isTeamcityBuild = project.kotlinBuildProperties.isTeamcityBuild

findProperty("deployVersion")?.let {
    assert(findProperty("build.number") != null) { "`build.number` parameter is expected to be explicitly set with the `deployVersion`" }
}

val kotlinApiVersionForModulesUsedInIDE: String get() = extra["kotlinApiVersionForModulesUsedInIDE"] as String

extra["kotlin_root"] = rootDir

val jpsBootstrap = configurations.create("jpsBootstrap")

val commonBuildDir = File(rootDir, "build")
val distDir = "$rootDir/dist"
val distKotlinHomeDir = "$distDir/kotlinc"
extra["distKotlinHomeDir"] = distKotlinHomeDir
val distLibDir = "$distKotlinHomeDir/lib"
val commonLocalDataDir = "$rootDir/local"
val ideaSandboxDir = "$commonLocalDataDir/ideaSandbox"
val artifactsDir = "$distDir/artifacts"
val ideaPluginDir = "$artifactsDir/ideaPlugin/Kotlin"

// TODO: use "by extra()" syntax where possible
extra["distLibDir"] = project.file(distLibDir)
extra["commonLocalDataDir"] = project.file(commonLocalDataDir)
extra["ideaSandboxDir"] = project.file(ideaSandboxDir)
extra["ideaPluginDir"] = project.file(ideaPluginDir)

rootProject.apply {
    from(rootProject.file("gradle/versions.gradle.kts"))
    from(rootProject.file("gradle/checkArtifacts.gradle.kts"))
    from(rootProject.file("gradle/checkCacheability.gradle.kts"))
}

pluginManager.apply("nodejs-configuration")

IdeVersionConfigurator.setCurrentIde(project)

val coreLibProjects = listOfNotNull(
    ":kotlin-stdlib",
    ":kotlin-stdlib-jdk7",
    ":kotlin-stdlib-jdk8",
    ":kotlin-test",
    ":kotlin-reflect",
    ":kotlin-metadata-jvm",
)
extra["coreLibProjects"] = coreLibProjects
val mppProjects = listOf(
    ":kotlin-stdlib",
    ":kotlin-test",
)
extra["mppProjects"] = mppProjects

val gradlePluginProjects = listOf(
    ":kotlin-gradle-plugin",
    ":kotlin-gradle-plugin-api",
    ":kotlin-gradle-plugin-annotations",
    ":kotlin-gradle-plugin-idea",
    ":kotlin-gradle-plugin-idea-browser-debug",
    ":kotlin-gradle-plugin-idea-proto",
    ":kotlin-import-models",
    ":kotlin-gradle-plugin-tcs-android",
    ":compose-compiler-gradle-plugin",
    ":kotlin-allopen",
    ":kotlin-noarg",
    ":kotlin-power-assert",
    ":kotlin-sam-with-receiver",
    ":kotlin-parcelize-compiler",
    ":kotlin-lombok",
    ":kotlin-assignment",
    ":kotlin-dataframe",
    ":gradle:kotlin-gradle-ecosystem-plugin"
)

// The root project applies common configuration explicitly here, after its `extra` is populated.
pluginManager.apply("common-configuration")

gradle.taskGraph.whenReady {
    fun Boolean.toOnOff(): String = if (this) "on" else "off"
    val profile = if (isTeamcityBuild.get()) "CI" else "Local"

    val proguardMessage = "proguard is ${kotlinBuildProperties.proguard.toOnOff()}"
    val jarCompressionMessage = "jar compression is ${kotlinBuildProperties.jarCompression.toOnOff()}"

    logger.warn(
        "$profile build profile is active ($proguardMessage, $jarCompressionMessage). " +
                "Use -Pteamcity=<true|false> to reproduce CI/local build"
    )
}

val dist = tasks.register("dist") {
    dependsOn(":kotlin-compiler:dist")
}

val createIdeaHomeForTests = tasks.register("createIdeaHomeForTests") {
    val ideaBuildNumberFileForTests = ideaBuildNumberFileForTests()
    val intellijSdkVersion = kotlinBuildProperties.versionsProperty("intellijSdk").get()
    outputs.dir(ideaHomePathForTests())
    doFirst {
        with(ideaBuildNumberFileForTests.get().asFile) {
            parentFile.mkdirs()
            writeText("IC-$intellijSdkVersion")
        }
    }
}
val ideaHomeForTests = configurations.consumable("ideaHomeForTests")
artifacts {
    add(ideaHomeForTests.name, createIdeaHomeForTests)
}

val publishedMark: NamedDomainObjectProvider<DependencyScopeConfiguration> = configurations.dependencyScope("publishedMark")
val publishedMarkElements: NamedDomainObjectProvider<ResolvableConfiguration> = configurations.resolvable("publishedMarkClasspath").apply {
    configure { extendsFrom(publishedMark) }
}
val localPublishedMark: NamedDomainObjectProvider<DependencyScopeConfiguration> = configurations.dependencyScope("localPublishedMark")
val localPublishedMarkElements: NamedDomainObjectProvider<ResolvableConfiguration> =
    configurations.resolvable("localPublishedMarkClasspath").apply {
        configure { extendsFrom(localPublishedMark) }
    }
dependencies {
    allprojects.forEach { p ->
        add(publishedMark.name, project(p.path, configuration = "publishedMark"))
        add(localPublishedMark.name, project(p.path, configuration = "localPublishedMark"))
    }
}

tasks {
    register("compileAll") {
        doNotTrackState("This is just a lifecycle task to compile all, we don't want to hash the inputs.")
        /*
         * Build cache tests don't work properly with KMP projects,
         * so such projects are temporarily excluded from them (KTI-2822)
         */
        val excludedNativePrefixes = listOf(
            ":native",
            ":libraries:tools:analysis-api-based-klib-reader:testProject",
            ":plugins:parcelize:parcelize-runtime",
            ":plugins:plugin-sandbox:plugin-annotations",
            ":kotlin-power-assert-runtime",
        )
        val projectsToRun = allprojects
            .filter {
                excludedNativePrefixes.none(it.path::startsWith) || kotlinBuildProperties.isKotlinNativeEnabled.get()
            }.map { it.path }
        val conf: FileCollection = configurations.detachedConfiguration(
            *projectsToRun.map {
                this.project.dependencies.project(it, configuration = "compileAll")
            }.toTypedArray()
        ).incoming.artifactView { lenient(true) }.files
        inputs.files(conf).withNormalizer(ClasspathNormalizer::class.java)
    }

    named<Delete>("clean") {
        delete(distDir)
        delete(layout.buildDirectory.dir("repo"))
    }

    register<Delete>("cleanupArtifacts") {
        delete = setOf(artifactsDir)
    }

    val coreLibsPublishable = coreLibProjects + listOf(":kotlin-stdlib-common")
    val coreLibsBuildable = coreLibProjects + listOf(":kotlin-stdlib-jvm-minimal-for-test", ":kotlin-stdlib-js-ir-minimal-for-test")

    register("coreLibsClean") {
        dependsOnAll(
            task = "clean",
            projects = coreLibProjects + coreLibsBuildable + coreLibsPublishable + ":kotlin-stdlib:samples"
        )
    }

    register("coreLibsAssemble") {
        dependsOnAll("assemble", coreLibsBuildable)
    }

    register("coreLibsInstall") {
        dependsOnAll("install", coreLibsPublishable)
    }

    register("coreLibsPublish") {
        dependsOnAll("publish", coreLibsPublishable)
    }

    val coreLibsTest = testLifecycleTask("coreLibsTest", QualityGate.Master) {
        dependsOnAll(
            task = "check",
            projects = coreLibsBuildable + listOf(
                ":kotlin-stdlib:samples",
                ":kotlin-test:kotlin-test-js-it",
                ":tools:binary-compatibility-validator",
                ":tools:jdk-api-validator",
            )
        )
    }

    testLifecycleTask("gradlePluginTest", QualityGate.Master) {
        gradlePluginProjects.forEach {
            dependsOn("$it:check")
        }
        dependsOn(":kotlin-gradle-plugin-dsl-codegen:test")
        dependsOn(":gradle:generators:gradle-compiler-types:test")
        dependsOn(":gradle:generators:gradle-compiler-options-dsl:test")
    }

    testLifecycleTask("gradlePluginIntegrationSmokeTest", QualityGate.None) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpAllParallelTests")
    }

    // Gradle Plugin Integration Tests,
    //   grouped by Gradle Version & type of test
    testLifecycleTask("gradlePluginIntegrationMasterTest", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpNativeTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpAndroidTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpDaemonsTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpJvmTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpJsTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpMppTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpOtherTestsGroupedByGradleVersion")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpWasmTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpNativeTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpNativeTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpAndroidTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpAndroidTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpDaemonsTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpDaemonsTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpJvmTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpJvmTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpJsTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpJsTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpMppTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpMppTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpOtherTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpOtherTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpWasmTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpWasmTestsGroupedByGradleVersion")
    }

    // Gradle Plugin Integration Tests
    //   grouped by Gradle Version
    //   experimental: Tested against 'gradlePluginIntegrationTest' for simplicity, latency and resource usage
    testLifecycleTask("gradlePluginIntegrationTest_master", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:testsGroupedByGradleVersion_master")
    }

    // === Build: CheckBuildTest (used only in `configurationCacheSmokeTests`) ==/
    register("gradlePluginIntegrationTest") {
        dependsOn(":kotlin-gradle-plugin-integration-tests:check")
    }

    // Nightly Gradle Plugin Integration Tests
    //   grouped by Gradle Version & type of test
    testLifecycleTask("gradlePluginIntegrationNightlyTest", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpNativeTests")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpSwiftExportTests")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpSwiftPMImportTests")
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpJsBrowserTestsGroupedByGradleVersion")
    }

    testLifecycleTask("kgpNativeTests", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpNativeTests")
    }

    testLifecycleTask("kgpSwiftExportTests", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpSwiftExportTests")
    }

    testLifecycleTask("kgpSwiftPMImportTests", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpSwiftPMImportTests")
    }

    testLifecycleTask("kgpJsBrowserTestsGroupedByGradleVersion", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpJsBrowserTestsGroupedByGradleVersion")
    }

    // Temp. Should be moved to gradlePluginIntegrationNightlyTest later
    testLifecycleTask("kgpAndroidTestsGroupedByGradleVersionNightlyTemp", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:kgpAndroidTestsGroupedByGradleVersionNightly")
    }

    // Nightly Gradle Plugin Integration Tests
    //   grouped by Gradle Version
    //   experimental: Tested against 'gradlePluginIntegrationNightlyTest' for simplicity latency and resource usage
    testLifecycleTask("gradlePluginIntegrationTest_nightly", QualityGate.Undefined) {
        dependsOn(":kotlin-gradle-plugin-integration-tests:testsGroupedByGradleVersion_nightly")
    }

    testLifecycleTask("jvmCompilerTest", QualityGate.Master) {
        if (!isTeamcityBuild.get()) {
            dependsOn(":compiler:jvm.tests:locaJjvmCompilerTests")
        }
        dependsOn(":compiler:tests-common-new:test")
        dependsOn(":compiler:tests-java8:test")
    }

    testLifecycleTask("jvmCodegenTest", QualityGate.Master) {
        dependsOn(":compiler:jvm.tests:aggregateTests")
    }

    val jvmCompilerIntegrationTest = testLifecycleTask("jvmCompilerIntegrationTest", QualityGate.Master) {
        dependsOn(
            ":kotlin-compiler-embeddable:test",
            ":kotlin-compiler-client-embeddable:test"
        )
    }

    // === Used by Native Image builds (in a separate TC project) ===
    testLifecycleTask("nativeImageCompilerTest", QualityGate.Nightly) {
        dependsOn(":kotlin-compiler-native-image:reachabilityMetadataTest")
        dependsOn(":kotlin-compiler-native-image:nativeImageBoxTest")
        dependsOn(":kotlin-compiler-native-image:nativeImageSmokeTest")
        dependsOn(":kotlin-compiler-native-image:nativeImageDaemonBoxTest")
    }

    testLifecycleTask("nativeImageBuildToolsAPITest", QualityGate.Nightly) {
        dependsOn(":compiler:build-tools:kotlin-build-tools-api-tests:testNativeImage")
        dependsOn(":compiler:build-tools:kotlin-build-tools-api-tests:check")
    }

    testLifecycleTask("jsCompilerTest", QualityGate.Master) {
        dependsOn(":js:js.tests:jsTest")
        dependsOn(":js:js.parser:test")
        dependsOn(":compiler:ir.serialization.js:test")
    }

    testLifecycleTask("jsES6Test", QualityGate.Master) {
        dependsOn(":js:js.tests:jsES6Test")
    }

    testLifecycleTask("jsES5InlineAnonymousFunctionsTest", QualityGate.Nightly) {
        dependsOn(":js:js.tests:jsES5InlineAnonymousFunctionsTest")
    }

    testLifecycleTask("jsES6InlineAnonymousFunctionsTest", QualityGate.Nightly) {
        dependsOn(":js:js.tests:jsES6InlineAnonymousFunctionsTest")
    }

    testLifecycleTask("jsES6ConstLetTest", QualityGate.Nightly) {
        dependsOn(":js:js.tests:jsES6ConstLetTest")
    }

    // TODO(KT-82969): Promote to QualityGate.Nightly
    testLifecycleTask("jsSwcTest", QualityGate.Undefined) {
        dependsOn(":js:js.tests:jsSwcTest")
    }

    testLifecycleTask("jsKlibCompatibilityTest", QualityGate.Master) {
        dependsOn(":js:js.tests:klib-compatibility:testMinimalInAggregate")
    }

    testLifecycleTask("wasmFirCompilerTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:test")
        // Windows WABT release requires Visual C++ Redistributable
        if (!kotlinBuildProperties.isTeamcityBuild.get() || !org.gradle.internal.os.OperatingSystem.current().isWindows) {
            dependsOn(":wasm:wasm.ir:test")
        }
    }

    testLifecycleTask("wasmJsBoxTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:wasmJsBoxTest")
    }

    testLifecycleTask("wasmJsBoxWithJscOnWindows", QualityGate.Undefined) {
        dependsOn(":wasm:wasm.tests:wasmJsBoxWithJscOnWindows")
    }

    testLifecycleTask("wasmJsSplittingTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:wasmJsSplittingTest")
    }

    testLifecycleTask("wasmJsMultiModuleTest", QualityGate.Nightly) {
        dependsOn(":wasm:wasm.tests:wasmJsMultiModuleTest")
    }

    testLifecycleTask("wasmWasiBoxTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:wasmWasiBoxTest")
    }

    testLifecycleTask("wasmIcTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:wasmIcTest")
    }

    testLifecycleTask("wasmMiscTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:wasmMiscTest")
    }

    testLifecycleTask("wasmFirCompilerExtraTest", QualityGate.Nightly) {
        dependsOn(":wasm:wasm.tests:wasmFirCompilerExtraTest")
    }

    testLifecycleTask("wasmKlibCompatibilityTest", QualityGate.Master) {
        dependsOn(":wasm:wasm.tests:klib-compatibility:testMinimalInAggregate")
    }

    testLifecycleTask("commonBackendTest", QualityGate.Master) {
        dependsOn(":compiler:ir.backend.common:test")
    }

    testLifecycleTask("codegenTarget8Jvm17Test", QualityGate.Master) {
        dependsOn(":compiler:tests-different-jdk:codegenTarget8Jvm17Test")
    }

    testLifecycleTask("codegenTarget17Jvm17Test", QualityGate.Master) {
        dependsOn(":compiler:tests-different-jdk:codegenTarget17Jvm17Test")
    }

    testLifecycleTask("androidCodegenTest", QualityGate.Master) {
        dependsOn(":compiler:android-tests:test")
    }

    // These tests run Native compiler and will be run in many different compilation modes that the compiler supports:
    // - different optimization modes
    // - different cache policies
    // - different GCs
    // ...
    testLifecycleTask("nativeCompilerTest", QualityGate.Master) {
        dependsOn(":compiler:ir.serialization.native:test")
        dependsOn(":kotlin-atomicfu-compiler-plugin:nativeTest")
        dependsOn(":plugins:plugin-sandbox:nativeTest")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:nativeTest")
        dependsOn(":libraries:tools:analysis-api-based-klib-reader:check")
        dependsOn(":native:native.tests:test")
        dependsOn(":native:native.tests:cli-tests:check")
        dependsOn(":native:native.tests:codegen-box:check")
        dependsOn(":native:native.tests:driver:check")
        dependsOn(":native:native.tests:gc-fuzzing-tests:engine:check")
        dependsOn(":native:native.tests:stress:check")
        dependsOn(":native:native.tests:litmus-tests:check")
    }

    // Part of Nightly but not NightlyMonitored
    testLifecycleTask("nativeCompilerTestXCTestEnabled", QualityGate.None) {
        dependsOn(":native:native.tests:test")
        dependsOn(":native:native.tests:codegen-box:test")
    }

    // Similar to nativeCompilerTest, but should be executed only on macOS host as these tests
    // technically or semantically depend on Xcode SDK.
    testLifecycleTask("nativeAppleSpecificTests", QualityGate.Master) {
        dependsOn(":native:objcexport-header-generator:check")
        dependsOn(":native:swift:swift-export-embeddable:check")
        dependsOn(":native:swift:swift-export-standalone:check")
        dependsOn(":native:swift:swift-export-ide:test")
        dependsOn(":native:swift:sir-light-classes:check")
    }

    testLifecycleTask("swiftExportTest", QualityGate.Master) {
        dependsOn("native:swift:sirAllTests")
    }

    // These are unit tests of Native compiler
    testLifecycleTask("nativeCompilerUnitTest", QualityGate.Master) {
        dependsOn(":native:kotlin-native-utils:check")
        dependsOn(":native:unsafe-mem:check")
        if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
            dependsOn(":kotlin-native:Interop:Indexer:check")
            dependsOn(":kotlin-native:Interop:StubGenerator:check")
            dependsOn(":kotlin-native:backend.native:check")
            dependsOn(":kotlin-native:tools:kdumputil:check")
            dependsOn(":kotlin-native:common:env:check")
            dependsOn(":kotlin-native:common:files:check")
            dependsOn(":kotlin-native:libclangInterop:check")
            dependsOn(":kotlin-native:libllvmext:check")
            dependsOn(":kotlin-native:llvmInterop:check")
        }
    }

    testLifecycleTask("nativeHostRuntimeTest", QualityGate.Master) {
        dependsOn(":kotlin-native:runtime:hostRuntimeTests")
    }

    testLifecycleTask("nativeKlibCompatibilityTest_firstStage", QualityGate.Master) {
        dependsOn(":native:native.tests:klib-compatibility:testMinimalInAggregate_firstStage")
    }

    testLifecycleTask("nativeKlibCompatibilityTest_secondStage", QualityGate.Master) {
        dependsOn(":native:native.tests:klib-compatibility:testMinimalInAggregate_secondStage")
    }

    testLifecycleTask("klibIrTest", QualityGate.Master) {
        dependsOn(":tools:binary-compatibility-validator:check")
        dependsOn(":native:native.tests:klib-ir-inliner:check")
        dependsOn(":native:native.tests:klib-ir-inliner:withPlatformLibs:check")
    }

    testLifecycleTask("commonBackendTestOnWindows", QualityGate.Master) {
        dependsOn(":native:native.tests:klib-ir-inliner:commonBackendTestOnWindows")
        dependsOn(":native:native.tests:klib-ir-inliner:withPlatformLibs:commonBackendTestOnWindows")
    }

    testLifecycleTask("compilerFrontendTest", QualityGate.Master) {
        dependsOn(":compiler:frontend.common-psi:test")
        dependsOn(":compiler:fir:raw-fir:psi2fir:test")
        dependsOn(":compiler:fir:raw-fir:light-tree2fir:test")
        dependsOn(":compiler:fir:raw-fir:mp-parsing2fir:test")
        dependsOn(":compiler:fir:analysis-tests:test")
    }

    testLifecycleTask("nightlyFirCompilerTest", QualityGate.Nightly) {
        dependsOn(":compiler:jvm.tests:nightlyTests")
        dependsOn(":compiler:fastJarFSLongTests")
    }

    // === Build: CheckBuildTest (used only in `configurationCacheSmokeTests`) ===
    val scriptingTest = testLifecycleTask("scriptingJvmTest", QualityGate.Master) {
        dependsOn(":kotlin-scripting-compiler:test")
        dependsOn(":kotlin-scripting-common:test")
        dependsOn(":kotlin-scripting-jvm:test")
        dependsOn(":kotlin-scripting-jvm-host-test:test")
        dependsOn(":plugins:scripting:scripting-tests:test")
        dependsOn(":kotlin-scripting-dependencies:test")
        dependsOn(":kotlin-scripting-dependencies-maven:test")
        dependsOn(":kotlin-scripting-dependencies-maven-all:test")
        // see comments on the task in kotlin-scripting-jvm-host-test
//        dependsOn(":kotlin-scripting-jvm-host-test:embeddableTest")
        dependsOn(":kotlin-main-kts-test:test")
        dependsOn(":kotlin-scripting-jsr223-test:test")
        dependsOn(":examples:scripting-jsr223-daemon:test")
        dependsOn(":examples:scripting-jsr223-bta:test")
    }

    val incrementalCompilationTest = testLifecycleTask("incrementalCompilationTest", QualityGate.Master) {
        dependsOn(":compiler:incremental-compilation-impl:test")
    }

    val compilerPluginTest = testLifecycleTask("compilerPluginTest", QualityGate.Master) {
        dependsOn(":kotlin-allopen-compiler-plugin:test")
        dependsOn(":kotlin-assignment-compiler-plugin:test")
        dependsOn(":kotlin-atomicfu-compiler-plugin:test")
        dependsOn(":kotlin-atomicfu-compiler-plugin:jsBoxTest")
        dependsOn(":plugins:plugin-sandbox:test")
        dependsOn(":plugins:plugin-sandbox:plugin-sandbox-ic-test:test")
        dependsOn(":plugins:jvm-abi-gen:test")
        dependsOn(":plugins:js-plain-objects:compiler-plugin:test")
        dependsOn(":plugins:js-plain-objects:compiler-plugin:jsBoxTest")
        dependsOn(":kotlinx-serialization-compiler-plugin:test")
        dependsOn(":kotlinx-serialization-compiler-plugin:jsBoxTest")
        dependsOn(":kotlin-lombok-compiler-plugin:test")
        dependsOn(":kotlin-noarg-compiler-plugin:test")
        dependsOn(":kotlin-sam-with-receiver-compiler-plugin:test")
        dependsOn(":kotlin-power-assert-compiler-plugin:test")
        dependsOn(":plugins:plugins-interactions-testing:test")
        dependsOn(":kotlin-dataframe-compiler-plugin:test")
        dependsOn(scriptingTest)
    }

    testLifecycleTask("composePluginTest", QualityGate.Master) {
        dependsOn(":plugins:compose-compiler-plugin:test")
        dependsOn(":plugins:compose-compiler-plugin:compiler:test")
        dependsOn(":plugins:compose-compiler-plugin:group-mapping:test")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:test")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:jsBoxTest")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:runtime-test-utils:jvmTest")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:integration-tests:jvmTest")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:integration-tests:protobuf-test-classes:test")
        dependsOn(":plugins:compose-compiler-plugin:compiler-hosted:integration-tests:test")
    }

    testLifecycleTask("jklibTest", QualityGate.Master) {
        dependsOn(":compiler:jklib.tests:test")
    }

    // === Build: CheckBuildTest (used only in `configurationCacheSmokeTests`) ===
    testLifecycleTask("miscCompilerTest", QualityGate.Master) {
        dependsOn(":compiler:test")
        dependsOn(":compiler:tests-integration:test")
        dependsOn(":compiler:java-direct:test")
        dependsOn(":kotlin-compiler-embeddable:test")
        dependsOn(incrementalCompilationTest)
        dependsOn(jvmCompilerIntegrationTest)
        dependsOn(compilerPluginTest)
        dependsOn(":kotlin-daemon-tests:test")
        dependsOn(":compiler:arguments:check")
        dependsOn(":compiler:multiplatform-parsing:jvmTest")
        dependsOn(":compiler:fir:modularized-tests:test")
        dependsOn(":compiler:util:test")
        dependsOn(":core:compiler.common:test")
        dependsOn(":core:error.handling:check")
        dependsOn(":core:names:check")
        dependsOn(":core:names.jvm:check")
        dependsOn(":core:language.model:check")
        // Not `check`: it also runs Wasm tests, whose npm install task is incompatible with the configuration cache
        dependsOn(":core:language.syntax:jvmTest")
        dependsOn(":core:language.syntax:checkKotlinAbi")
        dependsOn(":core:language.syntax:checkForeignClassUsage")
        dependsOn(":core:language.targets:check")
        dependsOn(":core:language.targets.jvm:check")
        dependsOn(":core:language.targets.js:check")
        dependsOn(":core:language.targets.wasm:check")
        dependsOn(":core:language.targets.native:check")
        dependsOn(":core:language.targets.common:check")
        dependsOn(":core:language.version-settings:check")
        dependsOn(":core:language.version-settings:test")
    }

    testLifecycleTask("miscCompilerOsSpecificTest", QualityGate.Undefined) {
        dependsOn(scriptingTest)
        dependsOn(":compiler:tests-integration:test")
        dependsOn(incrementalCompilationTest)
        dependsOn(":kotlin-daemon-tests:test")
    }

    val toolsTest = testLifecycleTask("toolsTest", QualityGate.Master) {
        dependsOn(":tools:kotlinp-jvm:test")
        dependsOn(":native:kotlin-klib-commonizer:test")
        dependsOn(":native:kotlin-klib-commonizer-api:test")
        dependsOn(":kotlin-tooling-core:check")
        dependsOn(":kotlin-tooling-metadata:check")
        dependsOn(":tools:ide-plugin-dependencies-validator:test")
        dependsOn(":tools:stats-analyser:test")
        dependsOn(":libraries:tools:abi-validation:abi-tools:check")
        dependsOn(":libraries:tools:abi-validation:abi-tools-api:check")
        dependsOn(":libraries:tools:abi-validation:abi-tools-embeddable:check")
        dependsOn(":libraries:tools:abi-validation:abi-tools-tests:check")
        dependsOn(":build-tools:libraries:native-host:check")
    }

    val examplesTest = testLifecycleTask("examplesTest", QualityGate.Master) {
        dependsOn(dist)
        project(":examples").subprojects.forEach { p ->
            dependsOn("${p.path}:check")
        }
    }

    testLifecycleTask("documentationModelTest", QualityGate.Master) {
        dependsOn(":tools:kotlin-documentation-model:analyzer:check")
        dependsOn(":tools:kotlin-documentation-model:model:check")
    }

    testLifecycleTask("miscTest", QualityGate.Master) {
        dependsOn(coreLibsTest)
        dependsOn(toolsTest)
        dependsOn(examplesTest)
        dependsOn(":kotlin-build-common:test")
        dependsOn(":core:descriptors.runtime:test")
        dependsOn(":kotlin-util-io:test")
        dependsOn(":kotlin-util-klib:test")
        dependsOn(":kotlin-util-klib-abi:test")
        dependsOn(":kotlinx-metadata-klib:test")
        dependsOn(":compiler:ir.validation:test")
        dependsOn(":compiler:ir.serialization.common:test")
        dependsOn(":generators:test")
    }

    testLifecycleTask("buildToolsApiTest", QualityGate.Master) {
        dependsOn(":compiler:build-tools:kotlin-build-tools-api:check")
        dependsOn(":compiler:build-tools:kotlin-build-tools-api-jps:check")
        dependsOn(":compiler:build-tools:kotlin-build-tools-api-tests:check")
        dependsOn(":compiler:build-tools:kotlin-build-tools-api-forward-tests:check")
        dependsOn(":compiler:build-tools:kotlin-build-tools-impl:check")
        dependsOn(":kotlin-ic-event-report:check")
    }

    testLifecycleTask("buildToolsApiKotlinVersionCheck", QualityGate.None) {
        dependsOn(":compiler:build-tools:kotlin-build-tools-api-tests:checkCompatibilityCoverage")
    }

    testLifecycleTask("frontendApiTests", QualityGate.Master) {
        dependsOn(":analysis:analysisAllTests")
    }

    // === Build: CheckBuildTest (used only in `configurationCacheSmokeTests`) ===
    testLifecycleTask("jps-tests", QualityGate.Master) {
        dependsOn(dist)
        dependsOn(":jps:jps-plugin:test")
        dependsOn(":jps:jps-plugin:testWithBuildToolsApi")
    }

    testLifecycleTask("kaptTests", QualityGate.Master) {
        dependsOn(":kotlin-annotation-processing:test")
        dependsOn(":kotlin-annotation-processing-base:test")
        dependsOn(":kotlin-annotation-processing-cli:test")
    }

    testLifecycleTask("parcelizeTests", QualityGate.Master) {
        dependsOn(":plugins:parcelize:parcelize-compiler:test")
    }

    testLifecycleTask("codebaseTests", QualityGate.Master) {
        dependsOn(":repo:auto-code-review:test")
        dependsOn(":repo:codebase-tests:test")
        dependsOn(":repo:codebase-tests:withBinariesTest")
        dependsOn(":repo:test-runtime:test")
    }

    testLifecycleTask("codebaseTestsNightly", QualityGate.Undefined) {
        dependsOn(":repo:codebase-tests:nightlyTests")
    }

    testLifecycleTask("artifactsTest", QualityGate.Master) {
        dependsOn(":repo:artifacts-tests:test")
    }

    testLifecycleTask("statisticsTests", QualityGate.Master) {
        dependsOn(":kotlin-gradle-statistics:test")
    }

    testLifecycleTask("validateIdePluginDependencies", QualityGate.Master) {
        dependsOn(":tools:ide-plugin-dependencies-validator:checkIdeDependenciesConfiguration")
    }

    val test = register("test") {
        doLast {
            throw GradleException("Don't use directly, use aggregate '*Test' tasks instead")
        }
    }

    named("check") {
        dependsOn(test)
    }

    named("checkBuild") {
        if (kotlinBuildProperties.isTeamcityBuild.get()) {
            val bootstrapKotlinVersion = bootstrapKotlinVersion
            doFirst {
                println("##teamcity[setParameter name='bootstrap.kotlin.version' value='$bootstrapKotlinVersion']")
            }
        }
    }

    register("publishGradlePluginArtifacts") {
        idePluginPublishingLatch {
            dependsOnKotlinGradlePluginPublish()
        }
    }

    register("publishKotlinDistForIde") {
        dependsOn(":prepare:ide-plugin-dependencies:kotlin-dist-for-ide:publish")
    }

    register("publishNativeEmbeddable") {
        dependsOn(":kotlin-native:prepare:kotlin-native-compiler-embeddable:publish")
    }

    fun registerSpecialPublishingTasks(
        nameSuffix: String,
        artifactProjectList: List<String>,
        latch: Project.(() -> Unit) -> Unit = { block -> block() },
    ) {
        register("publish$nameSuffix") {
            latch {
                dependsOn(artifactProjectList.map { "$it:publish" })
            }
        }

        register("install$nameSuffix") {
            latch {
                dependsOn(artifactProjectList.map { "$it:install" })
            }
        }
    }

    registerSpecialPublishingTasks(
        nameSuffix = "IdeArtifacts",
        artifactProjectList = CompilerModules.compilerArtifactsForIde,
        latch = Project::idePluginPublishingLatch
    )

    registerSpecialPublishingTasks(nameSuffix = "AnalysisApiArtifacts", artifactProjectList = CompilerModules.analysisApiArtifacts)

    register<Exec>("mvnInstall") {
        group = "publishing"
        workingDir = rootProject.projectDir.resolve("libraries")
        commandLine = getMvnwCmd() + listOf("clean", "install", "-DskipTests")
        inputs.files(localPublishedMarkElements.get().incoming.artifactView { lenient(true) }.files)
            .withPathSensitivity(PathSensitivity.NONE)
            .withPropertyName("localPublishedMarks")
        doFirst {
            environment("JDK_1_8", getToolchainJdkHomeFor(JdkMajorVersion.JDK_1_8).get())
        }
    }
    val mvnPublishTask = register<Exec>("mvnPublish") {
        group = "publishing"
        workingDir = rootProject.projectDir.resolve("libraries")
        commandLine = getMvnwCmd() + listOf(
            "clean", "deploy", "--activate-profiles=noTest,local-bootstrap",
            "-Dinvoker.skip=true", "-DskipTests",
            "-Ddeploy-snapshot-repo=local",
            "-Ddeploy-snapshot-url=file://${rootProject.projectDir.resolve("build/repo")}",
            "-Dlocal-bootstrap-url=file://${rootProject.projectDir.resolve("build/repo")}",
        )
        inputs.files(publishedMarkElements.get().incoming.artifactView { lenient(true) }.files)
            .withPathSensitivity(PathSensitivity.NONE)
            .withPropertyName("publishedMarks")

        val jdkToolchain1_8 = getToolchainJdkHomeFor(JdkMajorVersion.JDK_1_8)
        doFirst {
            environment("JDK_1_8", jdkToolchain1_8.get())
        }
    }

    // 'mvnPublish' is required for local bootstrap
    if (!kotlinBuildProperties.isTeamcityBuild.get()) {
        register("publish") {
            group = "publishing"
            inputs.files(publishedMarkElements.get().incoming.artifactView { lenient(true) }.files)
                .withPathSensitivity(PathSensitivity.NONE)
                .withPropertyName("publishedMarks")
            finalizedBy(mvnPublishTask)
        }
    }

    register<Exec>("installJps") {
        inputs.files(localPublishedMarkElements.get().incoming.artifactView { lenient(true) }.files)
            .withPathSensitivity(PathSensitivity.NONE)
            .withPropertyName("localPublishedMarks")
        group = "publishing"
        workingDir = rootProject.projectDir.resolve("libraries")
        commandLine = getMvnwCmd() + listOf("clean", "install", "-DskipTests", "-DexcludeTestModules=true")
        val jdk8Home = getToolchainJdkHomeFor(JdkMajorVersion.JDK_1_8)
        doFirst {
            environment("JDK_1_8", jdk8Home.get())
        }
    }
}

val zipCompiler = tasks.register("zipCompiler", Zip::class) {
    dependsOn(dist)
    destinationDirectory.set(file(distDir))
    archiveFileName.set("kotlin-compiler-${project.version}.zip")

    from(distKotlinHomeDir)
    into("kotlinc")

    doLast {
        logger.lifecycle("Compiler artifacts packed to ${archiveFile.get().asFile.absolutePath}")
    }
}

fun Project.secureZipTask(name: String, zipTask: TaskProvider<Zip>): TaskProvider<Task> {
    val checkSumTask: TaskProvider<Checksum> = tasks.register("${zipTask.name}Checksum", Checksum::class) {
        dependsOn(zipTask)
        inputFiles.setFrom(zipTask.map { it.outputs.files.singleFile })
        outputDirectory.fileProvider(zipTask.map { it.outputs.files.singleFile.parentFile.resolve("checksums") })
        checksumAlgorithm.set(Checksum.Algorithm.SHA256)
    }

    // Don't use Copy task, because it declares the full destination directory as an output
    val copyChecksumTask = tasks.register("${zipTask.name}ChecksumCopy") {
        dependsOn(checkSumTask)

        val checksumFileName: Provider<String> = zipTask.map { "${it.outputs.files.singleFile.name}.sha256" }
        val checksumFile: Provider<RegularFile> = checkSumTask.map { it.outputDirectory.file(checksumFileName.get()).get() }
        val outputFile: Provider<File> = zipTask.map { it.outputs.files.singleFile.parentFile.resolve(checksumFileName.get()) }

        inputs.file(checksumFile)
        outputs.file(outputFile)

        doLast {
            checksumFile.get().asFile.copyTo(outputFile.get(), overwrite = true)
        }
    }

    val signTask = tasks.register("${zipTask.name}Sign", Sign::class) {
        description = "Signs the archive produced by the '" + zipTask.name + "' task."
        sign(zipTask.get())
    }

    return tasks.register(name) {
        dependsOn(copyChecksumTask)
        dependsOn(signTask)
    }
}

signing {
    useGpgCmd()
}

val zipCompilerWithSignature = secureZipTask("zipCompilerWithSignature", zipCompiler)

configure<IdeaModel> {
    module {
        excludeDirs.addAll(
            files(
                commonLocalDataDir,
                ".kotlin",
                "test.output",
                "dist",
                "tmp",
                "intellij",
            )
        )
    }
}

if (kotlinBuildProperties.isCacheRedirectorEnabled.get()) {
    configureJsCacheRedirector()
}

afterEvaluate {
    checkExpectedGradlePropertyValues()
}

plugins.withType(org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin::class.java) {
    the<NpmExtension>().packageLockMismatchReport.set(LockFileMismatchReport.WARNING)
}

plugins.withType(org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin::class.java) {
    the<WasmNpmExtension>().packageLockMismatchReport.set(LockFileMismatchReport.WARNING)
}

// Keep shared npm workspace versions aligned with committed lockfiles when CI overrides the project version.
tasks.withType<KotlinSetupSharedNpmProjectTask>().configureEach {
    rootPackageVersion.set(kotlinBuildProperties.defaultSnapshotVersion)
}

// Local JS lockfiles include browser tooling not configured on TeamCity.
tasks.withType<LockStoreTask>().configureEach {
    if (name == "kotlinStoreJsPackageLock" && !tasks.withType<KotlinSetupSharedNpmProjectTask>().isEmpty()) {
        // The legacy task has the same name but finalizes this property.
        lockFileMismatchReport.set(
            if (kotlinBuildProperties.isTeamcityBuild.get()) LockFileMismatchReport.FAIL else LockFileMismatchReport.WARNING
        )
    }
}

tasks.register<TestFederationInferAffectedDomainsTask>("inferAffectedDomains")
tasks.register<PlanTestFederationTask>("planTestFederation")

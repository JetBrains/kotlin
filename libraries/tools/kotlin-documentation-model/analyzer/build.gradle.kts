/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

import org.jetbrains.kotlin.testFederation.Domain.AnalysisApi
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    `java-test-fixtures`
    id("test-inputs-check")
}

kotlin {
    explicitApi()
}

val intellijVersion = kotlinBuildProperties.versionsProperty("intellijSdk").get()

dependencies {
    api(project(":tools:kotlin-documentation-model:model"))

    implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    implementation(libs.jackson.module.kotlin)
    implementation(libs.jsoup)
    implementation(libs.jetbrains.markdown)

    runtimeOnly(commonDependency("com.fasterxml:aalto-xml"))
    runtimeOnly(libs.intellij.fastutil)
    runtimeOnly(commonDependency("org.codehaus.woodstox:stax2-api"))
    runtimeOnly(commonDependency("one.util:streamex"))
    runtimeOnly("com.jetbrains.intellij.platform:util-jdom:$intellijVersion") { isTransitive = false }
    runtimeOnly(libs.kotlinx.serialization.core) { isTransitive = false }

    implementation(project(":analysis:analysis-api"))
    implementation(project(":analysis:analysis-api-standalone"))
    implementation(project(":analysis:light-classes-base"))
    runtimeOnly(project(":analysis:analysis-api-platform-interface"))
    runtimeOnly(project(":analysis:analysis-api-fir"))
    runtimeOnly(project(":analysis:low-level-api-fir"))
    runtimeOnly(project(":analysis:symbol-light-classes"))
    runtimeOnly(project(":analysis:analysis-api-standalone:analysis-api-standalone-fir"))

    implementation(project(":compiler:cli-base"))
    implementation(project(":core:language.targets.common"))
    implementation(project(":core:language.targets.jvm"))
    implementation(project(":js:js.config"))
    implementation(project(":native:native.config"))
    implementation(project(":wasm:wasm.config"))

    testFixturesImplementation(kotlinStdlib())
    testFixturesImplementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    testFixturesImplementation(project(":analysis:analysis-api"))
    // Brings in the Analysis API test framework (via its testFixtures API) and the standalone-mode configurator.
    testFixturesApi(testFixtures(project(":analysis:analysis-api-standalone")))
    testFixturesApi(kotlinTest("junit5"))
    testFixturesImplementation(testFixtures(project(":generators:test-generator")))
    testFixturesApi(testFixtures(project(":compiler:test-infrastructure-utils")))
    testFixturesImplementation(testFixtures(project(":compiler:test-infrastructure")))
    testFixturesImplementation(testFixtures(project(":compiler:tests-common-new")))
    testFixturesImplementation(project(":core:language.targets.common"))
    testFixturesImplementation(project(":core:language.targets.js"))
    testImplementation(intellijCore())
    testImplementation(libs.junit.jupiter.params)
}

//region Kotlin/Native stdlib klib, needed by tests with `NATIVE`-platform source sets.
// `:kotlin-native:*` projects only exist with `kotlin.native.enabled=true`; otherwise the property is absent
// and tests that need it are skipped via `Assume` (see `nativeStdlibKlib` in TestSupport.kt).
if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
    val nativeStdlibKlib = configurations.dependencyScope("nativeStdlibKlib")
    val nativeStdlibKlibClasspath = configurations.resolvable("nativeStdlibKlibClasspath") {
        extendsFrom(nativeStdlibKlib.get())
    }
    dependencies {
        nativeStdlibKlib(project(":kotlin-native:runtime", configuration = "nativeStdlib"))
    }
    tasks.withType<Test>().configureEach {
        jvmArgumentProviders.add(
            objects.newInstance<SystemPropertyClasspathProvider>().apply {
                property.set("kotlin.native.stdlib.klib.path")
                classpath.from(nativeStdlibKlibClasspath)
            }
        )
    }
}
//endregion

//region Kotlin stdlib sources, needed by tests that verify documentation generated for the standard library.
val kotlinStdlibSourcesDir: File = file("$rootDir/libraries/stdlib")
tasks.withType<Test>().configureEach {
    addDirectoryProperty(kotlinStdlibSourcesDir, "kotlinStdlibSourcesDir")

    testFederation {
        smokeTests()
        contractTestsFor(AnalysisApi)
    }
}
//endregion


projectTests {
    // Test code reads these resources directly by file path (not via the classpath), so they must be
    // declared explicitly or `test-inputs-check` flags them as undeclared inputs.
    testData(project.isolated, "src/test/resources")
    testData(project.isolated, "src/testData")

    testGenerator("org.jetbrains.kotlin.documentation.analyzer.GenerateDocumentationAnalyzerTestsKt", generateTestsInBuildDirectory = true)

    // The declaration ID golden tests run on the Analysis API test framework, whose JVM environment
    // configurator builds module classpaths from these stdlib, JDK, and annotations locations.
    withTestJar()
    withAnnotations()
    withMockJdkRuntime()
    withMockJdkAnnotationsJar()

    // Built stdlib artifacts per platform, exposed as `kotlin.*.stdlib.path` system properties (see `stdlibFor`).
    withJvmStdlibAndReflect()
    withStdlibCommon()
    withWasmRuntime()
    withJsRuntime()

    // Single test task running tests with symbols java analysis (K2).
    testTask()
}
//endregion

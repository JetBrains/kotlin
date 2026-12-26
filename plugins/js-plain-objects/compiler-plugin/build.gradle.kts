import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages
import org.jetbrains.kotlin.gradle.targets.js.KotlinJsCompilerAttribute
import org.jetbrains.kotlin.testFederation.Domain.AnalysisApi
import org.jetbrains.kotlin.testFederation.Domain.CommonBackend
import org.jetbrains.kotlin.testFederation.Domain.Frontend
import org.jetbrains.kotlin.testFederation.Domain.Js
import org.jetbrains.kotlin.testFederation.testFederation

description = "JavaScript Plain Objects Compiler Plugin"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
    id("d8-configuration")
    id("test-inputs-check")
    id("test-data-manager")
}

val jsoIrRuntimeForTests = configurations.create("jsoIrRuntimeForTests") {
    attributes {
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
        attribute(KotlinJsCompilerAttribute.jsCompilerAttribute, KotlinJsCompilerAttribute.ir)
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_RUNTIME))
    }
}

dependencies {
    embedded(project(":plugins:js-plain-objects:compiler-plugin:js-plain-objects.common")) { isTransitive = false }
    embedded(project(":plugins:js-plain-objects:compiler-plugin:js-plain-objects.k2")) { isTransitive = false }
    embedded(project(":plugins:js-plain-objects:compiler-plugin:js-plain-objects.backend")) { isTransitive = false }
    embedded(project(":plugins:js-plain-objects:compiler-plugin:js-plain-objects.cli")) { isTransitive = false }

    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":js:js.tests")))
    testFixturesApi(testFixtures(project(":analysis:low-level-api-fir:low-level-api-fir-compiler-tests")))

    testFixturesImplementation(project(":plugins:js-plain-objects:compiler-plugin:js-plain-objects.cli"))
    testFixturesImplementation(testFixtures(project(":generators:test-generator")))

    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)

    jsoIrRuntimeForTests(project(":plugins:js-plain-objects:runtime")) { isTransitive = false }

    embedded(project(":plugins:js-plain-objects:runtime")) {
        attributes {
            attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
            attribute(KotlinJsCompilerAttribute.jsCompilerAttribute, KotlinJsCompilerAttribute.ir)
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_RUNTIME))
        }
        isTransitive = false
    }
}

optInToExperimentalCompilerApi()

sourceSets {
    "main" { none() }
    "test" { projectDefault() }
    "testFixtures" { projectDefault() }
}

publish {
    artifactId = "kotlinx-js-plain-objects-compiler-plugin"
}

runtimeJar()
sourcesJar()
javadocJar()

projectTests {
    // The two-stage JS box tests are a separate task to run in a JVM of their own. The tests of a JVM share one application environment,
    // and an Analysis API test fails with "Called from a write action" if a compiler test has created it. The grouping engine makes
    // this more likely.
    val jsBoxTests = "org.jetbrains.kotlinx.jspo.runners.JsPlainObjectsBoxTestGenerated*"
    testTask(
        taskName = "jsBoxTest",
        enableGroupingTestEngine = true,
        skipInLocalBuild = false,
    ) {
        groupingEngineSettings(batchSize = 1, simultaneousBatches = 8) // Every test is isolated.
        filter.includeTestsMatching(jsBoxTests)
        setUpJsIrBoxTests()

        testFederation {
            contractTestsFor(Js)
        }
    }

    testTask {
        filter.excludeTestsMatching(jsBoxTests)
        setUpJsIrBoxTests()

        testFederation {
            contractTestsFor(Frontend, CommonBackend, Js, AnalysisApi)
        }
    }

    testGenerator("org.jetbrains.kotlinx.jspo.TestGeneratorKt", generateTestsInBuildDirectory = true)

    withJsRuntime()

    testData(project(":js:js.translator").isolated, "testData/_commonFiles")
    testData(project(":plugins:js-plain-objects:compiler-plugin").isolated, "testData")
}

fun Test.setUpJsIrBoxTests() {
    useJsIrBoxTests(buildDir = layout.buildDirectory)
    addClasspathProperty(jsoIrRuntimeForTests, "jso.runtime.path")
}

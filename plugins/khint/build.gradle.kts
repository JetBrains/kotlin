import org.jetbrains.kotlin.testFederation.Domain.Jvm
import org.jetbrains.kotlin.testFederation.testFederation

description = "Kotlin compiler plugin that adds fix hints to resolution errors (experimental)"

plugins {
    id("common-configuration")
    kotlin("jvm")
    id("java-test-fixtures")
    id("test-inputs-check")
    id("test-data-manager")
}

dependencies {
    compileOnly(project(":compiler:plugin-api"))
    compileOnly(project(":compiler:fir:plugin.api"))
    compileOnly(project(":compiler:fir:resolve"))
    compileOnly(project(":compiler:fir:checkers:checkers.common"))
    compileOnly(project(":compiler:frontend.common-psi"))
    // 'jvmClasspathRoots': the classes that can be imported are found by scanning the classpath.
    compileOnly(project(":compiler:cli-base"))
    compileOnly(project(":compiler:config.jvm"))
    compileOnly(intellijCore())

    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":compiler:jvm.tests")))
    testFixturesImplementation(project(":compiler:cli-base"))
    testFixturesImplementation(testFixtures(project(":generators:test-generator")))
    testFixturesImplementation(libs.junit.jupiter.api)

    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(toolsJar())
}

optInToExperimentalCompilerApi()

sourceSets {
    "main" { projectDefault() }
    "testFixtures" { projectDefault() }
    "test" { projectDefault() }
}

runtimeJar()

projectTests {
    testData(project.isolated, "testData")

    testGenerator("org.jetbrains.kotlin.khint.TestGeneratorKt", generateTestsInBuildDirectory = true)

    withJvmStdlibAndReflect()
    withMockJdkRuntime()
    withMockJdkAnnotationsJar()
    withTestJar()

    testTask {
        testFederation {
            contractTestsFor(Jvm)
        }
    }
}

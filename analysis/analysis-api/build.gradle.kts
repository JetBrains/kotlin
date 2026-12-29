import org.jetbrains.kotlin.build.foreign.registerForeignClassUsageTasks
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("kotlin-git.gradle-build-conventions.foreign-class-usage-checker")
    id("test-inputs-check")
    id("test-data-manager")
}

kotlin {
    explicitApiWarning()
}

dependencies {
    compileOnly(project(":core:language.model"))
    compileOnly(project(":core:language.targets"))
    compileOnly(project(":core:language.version-settings"))
    compileOnly(project(":compiler:psi:psi-api"))

    api(intellijCore())

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    testImplementation(testFixtures(project(":compiler:psi:psi-api")))
    testImplementation(testFixtures(project(":compiler:tests-common")))
    testImplementation(testFixtures(project(":analysis:test-data-manager")))
}

private val unstableNonPublicMarkers = listOf(
    "org.jetbrains.kotlin.analysis.api.KaImplementationDetail",
    "org.jetbrains.kotlin.analysis.api.KaNonPublicApi",
    "org.jetbrains.kotlin.analysis.api.KaIdeApi",
)

private val stableNonPublicMarkers = unstableNonPublicMarkers + listOf(
    "org.jetbrains.kotlin.analysis.api.KaExperimentalApi",
    "org.jetbrains.kotlin.analysis.api.KaPlatformInterface", // Platform interface is not stable yet
    "org.jetbrains.kotlin.analysis.api.KaContextParameterApi",
)

kotlin {
    explicitApi()

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation {
        filters {
            exclude.annotatedWith.addAll(stableNonPublicMarkers)
        }
    }
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

projectTests {
    // The shape changelogs, managed by `AnalysisApiChangelogTest`
    testData(project.isolated, "api")

    testCodebaseTask()
    testCodebaseTask(taskName = "testChangelogs", sourceSetName = "changelogTest", mirroredByTestDataManager = true)
}

testDataManager {
    // `AnalysisApiChangelogTest` is written by hand
    candidateClassPattern = ".*"
}

// The changelogs and the `@since` tags are a part of the API surface
tasks.named("updateApiSurface") {
    dependsOn("updateTestData")
}

// The codebase tests verify the sources that `updateTestData` rewrites
tasks.named { it == "testCodebase" || it == "testChangelogs" }.configureEach {
    mustRunAfter("updateTestData")
}

registerForeignClassUsageTasks {
    outputFile = file("api/analysis-api.foreign")
    nonPublicMarkers.addAll(stableNonPublicMarkers)
}

registerForeignClassUsageTasks(nameSuffix = "Unstable") {
    outputFile = file("api-unstable/analysis-api.foreign")
    nonPublicMarkers.addAll(unstableNonPublicMarkers)
}

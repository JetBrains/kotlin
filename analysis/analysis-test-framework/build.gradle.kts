import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
}

dependencies {
    testFixturesImplementation(kotlinStdlib())
    testFixturesImplementation(intellijCore())
    testFixturesApi(platform(libs.junit.bom))
    testFixturesImplementation(libs.junit.jupiter.api)

    testFixturesImplementation(kotlinTest("junit5"))
    testFixturesImplementation(project(":core:error.handling-psi"))
    testFixturesImplementation(project(":compiler:psi:psi-api"))
    testFixturesApi(testFixtures(project(":compiler:psi:psi-api")))
    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":compiler:jvm.tests")))
    testFixturesApi(testFixtures(project(":compiler:tests-common")))
    testFixturesImplementation(project(":analysis:analysis-api-platform-interface"))
    testFixturesImplementation(project(":analysis:analysis-api"))
    testFixturesImplementation(project(":analysis:analysis-internal-utils"))
    testFixturesApi(project(":analysis:analysis-api-standalone:analysis-api-standalone-fir"))
    testFixturesImplementation(project(":analysis:decompiled:decompiler"))
    testFixturesImplementation(project(":wasm:wasm.frontend"))
    testFixturesImplementation(project(":core:language.targets.common"))
    testFixturesApi(testFixtures(project(":analysis:test-data-manager")))
}

sourceSets {
    "main" { none() }
    "test" { none() }
    "testFixtures" { projectDefault() }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions.optIn.addAll(
        "org.jetbrains.kotlin.analysis.api.KaExperimentalApi",
        "org.jetbrains.kotlin.analysis.api.KaPlatformInterface",
        "org.jetbrains.kotlin.analysis.api.KaImplementationDetail",
        "org.jetbrains.kotlin.analysis.api.KaContextParameterApi",
        "org.jetbrains.kotlin.analysis.api.KaSpiExtensionPoint",
    )
}

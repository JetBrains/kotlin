
description = "Kotlin Java Direct Compiler Plugin"

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("test-inputs-check")
    id("java-test-fixtures")
}

dependencies {
    api(project(":core:compiler.common.jvm"))

    compileOnly(intellijCore())
    compileOnly(libs.intellij.asm)
    implementation(project(":compiler:frontend.common"))
    implementation(project(":compiler:frontend.common.jvm"))
    implementation(project(":compiler:plugin-api"))
    implementation(project(":compiler:fir:resolve"))
    implementation(project(":compiler:fir:fir-jvm"))
    implementation(project(":compiler:multiplatform-parsing"))

    // TODO: Stop using `KtLightSourceElement` as a wrapper (use `KmpSourceElement` and the related classes instead).
    // See KT-63046 and probably other, more specific issues about java-direct or the KMP parser.
    implementation(project(":compiler:frontend.common-psi"))

    testImplementation(intellijCore())
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.intellij.fastutil)
    testRuntimeOnly(libs.junit.jupiter.engine)
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

optInToExperimentalCompilerApi()

projectTests {
    testTask()
}

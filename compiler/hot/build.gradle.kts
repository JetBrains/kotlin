plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
    id("test-inputs-check")
}

dependencies {
    implementation(project(":compiler:cli"))
    implementation(project(":compiler:cli-jvm"))
    implementation(project(":compiler:cli-arguments"))
    implementation(project(":compiler:config"))
    implementation(project(":compiler:config.jvm"))
    implementation(project(":compiler:fir:entrypoint"))
    implementation(project(":compiler:fir:tree"))
    implementation(project(":compiler:fir:resolve"))
    implementation(project(":compiler:fir:semantics.api"))
    implementation(project(":compiler:plugin-api"))
    implementation(project(":compiler:psi:psi-api"))
    implementation(project(":compiler:util"))

    compileOnly(intellijCore())
    testImplementation(intellijCore())

    testImplementation(libs.junit.jupiter.api)
    testImplementation(kotlin("test"))
    testImplementation(libs.opentelemetry.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.intellij.fastutil)
    testRuntimeOnly(commonDependency("com.fasterxml:aalto-xml"))
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

projectTests {
    testTask()
}

optInToExperimentalCompilerApi()

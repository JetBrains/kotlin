plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
    id("test-inputs-check")
}

dependencies {
    implementation(project(":compiler:util"))
    implementation(project(":compiler:cli"))
    implementation(project(":compiler:cli-metadata"))
    implementation(project(":compiler:psi:psi-frontend-utils"))
    implementation(project(":compiler:config.jvm"))
    implementation(project(":core:descriptors"))
    implementation(project(":core:error.handling"))
    implementation(project(":compiler:ir.backend.common"))
    implementation(project(":compiler:backend"))
    implementation(project(":compiler:backend.jvm.entrypoint"))
    implementation(project(":compiler:plugin-api"))
    implementation(project(":compiler:fir:semantics.api"))
    implementation(project(":compiler:fir:fir-jvm"))
    implementation(project(":compiler:fir:entrypoint"))
    implementation(project(":compiler:fir:fir2ir"))
    implementation(project(":compiler:fir:fir2ir:jvm-backend"))
    implementation(project(":kotlin-util-io"))
    implementation(project(":kotlin-build-common"))
    implementation(project(":kotlin-util-klib-metadata"))
    implementation(project(":compiler:fir:fir-serialization"))
    implementation(project(":compiler:java-direct"))

    // The experimental frontend, which runs through the Analysis API. It is a prototype: a production compiler must not depend on it.
    implementation(project(":analysis:analysis-api"))
    implementation(project(":analysis:analysis-api-platform-interface"))
    implementation(project(":analysis:low-level-api-fir"))
    implementation(project(":analysis:analysis-api-fir"))
    implementation(project(":analysis:analysis-api-standalone"))
    implementation(project(":analysis:analysis-api-standalone:analysis-api-standalone-fir"))

    compileOnly(toolsJarApi())
    compileOnly(intellijCore())
    compileOnly(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    compileOnly(commonDependency("org.jetbrains.intellij.deps:jdom:2.0.6"))
    compileOnly(libs.kotlinx.coroutines.core.jvm)

    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

projectTests {
    testTask()
}

optInToExperimentalCompilerApi()

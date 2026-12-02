plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

description = "Test utils for Analysis API-based Objective-C and Swift exports"

dependencies {
    compileOnly(kotlinStdlib())

    api(project(":analysis:analysis-api-standalone"))
    runtimeOnly(project(":analysis:analysis-api-standalone:analysis-api-standalone-fir"))
    implementation(project(":native:native.config"))
    implementation(project(":compiler:util"))
    api(libs.junit.jupiter.api)
    api(libs.junit.jupiter.engine)
    api(libs.junit.jupiter.params)
}

sourceSets {
    "main" { projectDefault() }
}

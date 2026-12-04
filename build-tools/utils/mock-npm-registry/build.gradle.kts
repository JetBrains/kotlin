plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("test-inputs-check")
}

description = "A local npm registry for tests of the Kotlin Gradle Plugin. Not published."

configureKotlinCompileTasksGradleCompatibility()

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:$bootstrapKotlinVersion")
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.apache.commons.compress)
    constraints {
        implementation(libs.apache.commons.lang) {
            because("commons-compress depends on a commons-lang3 with CVE-2025-48924")
        }
    }
    compileOnly(libs.junit.jupiter.api)

    testImplementation(kotlin("test-junit5"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "kotlin.ExperimentalStdlibApi",
        )
    }
}

tasks.test {
    useJUnitPlatform()
}

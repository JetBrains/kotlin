import gradle.GradlePluginVariant
import gradle.enableKotlinSerializationPlugin

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    java
    kotlin("jvm")
    id("test-inputs-check")
}

publish()
sourcesJar()
javadocJar()
configureKotlinCompileTasksGradleCompatibility()
enableKotlinSerializationPlugin()

dependencies {
    val coreDepsVersion = libs.versions.kotlin.`for`.gradle.plugins.compilation.get()
    implementation(kotlin("stdlib", coreDepsVersion))
    // The same version as the one embedded into KGP together with this module
    val serializationVersion = GradlePluginVariant.GRADLE_MIN.compatibleKotlinxJsonSerializationVersion
    // Compiling against a newer version may cause runtime conflicts,
    // see https://github.com/Kotlin/kotlinx.serialization/issues/2968
    compileOnly(libs.kotlinx.serialization.core.jvm) {
        version {
            strictly(serializationVersion)
        }
    }
    implementation(libs.kotlinx.serialization.json) {
        version {
            require(serializationVersion)
        }
    }
    testImplementation(kotlin("test-junit5", coreDepsVersion))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

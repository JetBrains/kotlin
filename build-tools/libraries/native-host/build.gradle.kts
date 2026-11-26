import org.jetbrains.kotlin.testFederation.Domain.Native
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("kotlin-build-tools-library")
}

description = "Kotlin Build Tools description of the Kotlin/Native build host"

dependencies {
    testImplementation(libs.junit.jupiter.params)
    // The tests compare the library with the Kotlin/Native data in this module
    testImplementation(project(":native:kotlin-native-utils"))
    // @MustRunOnChangesInNative for those tests
    testImplementation(project(":repo:test-runtime"))
}

tasks.test {
    testFederation {
        contractTestsFor(Native)
    }
}

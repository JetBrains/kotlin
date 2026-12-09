import org.jetbrains.kotlin.testFederation.Domain.Native
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("kotlin-build-tools-library")
}

description = "Kotlin Build Tools description of the Kotlin/Native build host"

dependencies {
    // For KonanTarget in the public API. kotlin-konan-targets depends only on the stdlib.
    api(project(":native:kotlin-konan-targets"))

    testImplementation(libs.junit.jupiter.params)
    // HostManager, which the tests compare the library with
    testImplementation(project(":native:kotlin-native-utils"))
    // @MustRunOnChangesInNative for the tests that compare with HostManager
    testImplementation(project(":repo:test-runtime"))
}

tasks.test {
    testFederation {
        contractTestsFor(Native)
    }
}

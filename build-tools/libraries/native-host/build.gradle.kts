plugins {
    id("kotlin-build-tools-library")
}

description = "Kotlin Build Tools description of the Kotlin/Native build host"

dependencies {
    // For KonanTarget in the public API. kotlin-konan-targets depends only on the stdlib.
    api(project(":native:kotlin-konan-targets"))

    testImplementation(libs.junit.jupiter.params)
    // The tests compare the library with the Kotlin/Native data in this module
    testImplementation(project(":native:kotlin-native-utils"))
}

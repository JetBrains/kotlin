plugins {
    id("kotlin-build-tools-library")
}

description = "Kotlin Build Tools description of the Kotlin/Native build host"

dependencies {
    testImplementation(libs.junit.jupiter.params)
    // The tests compare the library with the Kotlin/Native data in this module
    testImplementation(project(":native:kotlin-native-utils"))
}

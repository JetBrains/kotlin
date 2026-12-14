plugins {
    kotlin("jvm")
}

dependencies {
    // The ':plugin' compiler plugin runs inside the Kotlin daemon during compilation and verifies
    // that the relocated lz4 classes are available on the daemon's classpath
    "kotlinCompilerPluginClasspath"(project(":plugin"))
}

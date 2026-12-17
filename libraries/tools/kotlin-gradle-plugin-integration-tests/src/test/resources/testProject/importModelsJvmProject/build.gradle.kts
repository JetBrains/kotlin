plugins {
    kotlin("jvm")
    `java-test-fixtures`
}

repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    runtimeOnly("com.google.guava:guava:12.0")
    "kotlinCompilerPluginClasspath"("org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:${property("kotlin_version")}")
    "kotlinCompilerPluginClasspathTestFixtures"("com.google.guava:guava:12.0")
}

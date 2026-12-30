plugins {
    kotlin("jvm")
    `java-test-fixtures`
}

repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation(files("libs/file-dependency.jar"))
    runtimeOnly("com.google.guava:guava:12.0")
    "kotlinCompilerPluginClasspath"("org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:${property("kotlin_version")}")
    "kotlinCompilerPluginClasspathTestFixtures"("com.google.guava:guava:12.0")
}

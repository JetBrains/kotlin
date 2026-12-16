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
}

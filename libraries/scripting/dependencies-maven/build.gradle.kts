import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    implementation(kotlinStdlib())
    api(project(":kotlin-scripting-dependencies"))

    implementation("org.apache.maven:maven-core:3.10.2")
    implementation("org.apache.maven.resolver:maven-resolver-connector-basic:2.0.26")
    implementation("org.apache.maven.resolver:maven-resolver-transport-file:2.0.26")
    implementation("org.apache.maven.resolver:maven-resolver-transport-apache:2.0.26")
    implementation("org.apache.maven.resolver:maven-resolver-impl:2.0.26")
    implementation(libs.apache.commons.io)

    testImplementation(testFixtures(project(":kotlin-scripting-dependencies")))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    testRuntimeOnly("org.slf4j:slf4j-nop:2.0.17")
    testImplementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    testImplementation(libs.kotlinx.coroutines.core)

    constraints {
        api(libs.apache.commons.lang)
        implementation("org.ow2.asm:asm:9.11.1") {
            because("CVE-2026-110260, see KT-91295")
        }
    }
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions.freeCompilerArgs.add("-Xallow-kotlin-package")
}

tasks.test {
    useJUnitPlatform()
}

publish()

runtimeJar()
sourcesJar()
javadocJar()

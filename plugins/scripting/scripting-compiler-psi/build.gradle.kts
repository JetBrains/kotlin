import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

description = "Kotlin Scripting Compiler Plugin PSI Support"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    compileOnly(project(":compiler:psi:psi-api"))
    compileOnly(project(":compiler:plugin-api"))
    compileOnly(project(":compiler:fir:plugin.api"))
    compileOnly(project(":compiler:fir:fir2ir:jvm-backend"))
    compileOnly(project(":compiler:fir:raw-fir:psi2fir"))
    compileOnly(project(":compiler:cli"))
    compileOnly(project(":compiler:cli-jvm"))
    compileOnly(project(":compiler:frontend.common-psi"))
    compileOnly(project(":core:reflection.common.jvm"))
    compileOnly(project(":compiler:ir.tree"))
    compileOnly(project(":compiler:backend.jvm.entrypoint"))
    compileOnly(project(":compiler:backend.common.jvm"))
    compileOnly(project(":compiler:serialization.common"))
    compileOnly(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    api(project(":kotlin-scripting-common"))
    api(project(":kotlin-scripting-jvm"))
    api(project(":kotlin-scripting-compiler"))
    api(project(":kotlin-scripting-compiler-impl"))
    api(kotlinStdlib())
    compileOnly(intellijCorePsiOnly())
    compileOnly(libs.intellij.asm)

    compileOnly(project(":core:descriptors"))
    compileOnly(project(":kotlin-util-klib-metadata"))
    runtimeOnly(project(":kotlin-reflect"))
}

optInToExperimentalCompilerApi()
optInToK1Deprecation()
optInToUnsafeDuringIrConstructionAPI()

sourceSets {
    "main" { projectDefault() }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        progressiveMode.set(false)
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}

publish()

runtimeJar()
sourcesJar()
javadocJar()

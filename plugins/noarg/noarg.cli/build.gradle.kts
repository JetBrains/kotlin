description = "Kotlin NoArg Compiler Plugin (CLI)"

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":kotlin-noarg-compiler-plugin.common"))
    api(project(":kotlin-noarg-compiler-plugin.k2"))
    api(project(":kotlin-noarg-compiler-plugin.backend"))
    compileOnly(project(":compiler:util"))
    compileOnly(project(":compiler:plugin-api"))
    compileOnly(project(":compiler:fir:plugin.api"))
    compileOnly(project(":compiler:ir.backend.common"))
    compileOnly(intellijCore())
}

optInToExperimentalCompilerApi()

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

runtimeJar()
sourcesJar()
javadocJar()

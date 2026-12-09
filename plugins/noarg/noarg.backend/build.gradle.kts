description = "Kotlin NoArg Compiler Plugin (Backend)"

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":compiler:ir.backend.common"))
    implementation(project(":core:descriptors"))
    implementation(project(":core:compiler.common.jvm"))
    compileOnly(project(":kotlin-noarg-compiler-plugin.common"))
    compileOnly(intellijCore())
    compileOnly(libs.intellij.asm)
    implementation(kotlinStdlib())
}

optInToUnsafeDuringIrConstructionAPI()

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

optInToK1Deprecation()

runtimeJar()
sourcesJar()
javadocJar()

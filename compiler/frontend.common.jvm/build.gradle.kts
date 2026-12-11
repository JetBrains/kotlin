plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":core:deserialization.common.jvm"))
    api(project(":compiler:frontend.common"))
    api(project(":compiler:psi:psi-api"))
    api(project(":core:compiler.common.jvm"))
    implementation(project(":compiler:psi:psi-utils"))
    implementation(project(":core:names.jvm"))
    implementation(project(":core:language.targets.jvm"))
    compileOnly(intellijCore())
    compileOnly(libs.kotlinx.coroutines.core.jvm)
    compileOnly(libs.intellij.asm)
    compileOnly(libs.intellij.fastutil)
    implementation(libs.vavr)
}

sourceSets {
    "main" { projectDefault() }
    "test" {}
}


plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("require-explicit-types")
}

dependencies {
    implementation(project(":core:compiler.common.jvm"))
    implementation(project(":core:metadata.jvm"))
    implementation(project(":compiler:config.jvm"))
    implementation(project(":compiler:psi:psi-frontend-utils"))
    implementation(project(":compiler:frontend.common"))
    implementation(project(":compiler:frontend.common.jvm"))
    implementation(project(":compiler:frontend.common.jvm-psi"))
    implementation(project(":compiler:fir:resolve"))
    implementation(project(":compiler:fir:checkers:checkers.common"))
    implementation(project(":compiler:fir:fir-deserialization"))

    // TODO: Get rid of the dependency on PSI, KT-63046
    implementation(project(":compiler:frontend.common-psi"))

    api(project(":core:deserialization.common.jvm"))

    compileOnly(intellijCore())
    compileOnly(libs.intellij.asm)
}

kotlin {
    compilerOptions.optIn.addAll(
        listOf(
            "org.jetbrains.kotlin.fir.symbols.SymbolInternals",
            "org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess",
            "org.jetbrains.kotlin.types.model.K2Only",
        )
    )
}

sourceSets {
    "main" { projectDefault() }
    "test" {}
}

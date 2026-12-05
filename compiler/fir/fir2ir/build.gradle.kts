plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("require-explicit-types")
}

dependencies {
    implementation(project(":core:descriptors"))
    implementation(project(":core:descriptors.jvm"))
    implementation(project(":compiler:fir:resolve"))
    implementation(project(":compiler:ir.tree"))
    implementation(project(":compiler:ir.backend.common"))
    implementation(project(":compiler:ir.serialization.common"))
    implementation(project(":compiler:fir:fir-serialization"))
    implementation(project(":compiler:fir:fir-deserialization"))
    implementation(project(":compiler:frontend.common.jvm"))
    implementation(project(":compiler:config.jvm"))
    implementation(project(":compiler:fir:fir-jvm"))
    implementation(project(":compiler:frontend.common-psi"))
    implementation(project(":core:compiler.common.web"))

    implementation(project(":compiler:java-direct")) // TODO: remove once KT-92378 is fixed

    compileOnly(intellijCore())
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
optInToObsoleteDescriptorBasedAPI()

sourceSets {
    "main" { projectDefault() }
}

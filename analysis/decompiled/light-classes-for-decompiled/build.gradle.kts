plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":compiler:psi:psi-api"))
    implementation(project(":compiler:psi:psi-utils"))
    api(project(":analysis:decompiled:decompiler"))
    api(project(":analysis:light-classes-base"))
    implementation(project(":analysis:analysis-api"))
    implementation(project(":core:error.handling-psi"))
    implementation(intellijCore())
}

kotlin {
    // The module builds light classes for the decompiled files of the decompiler.
    compilerOptions.optIn.add("org.jetbrains.kotlin.psi.KtPlatformInterface")
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

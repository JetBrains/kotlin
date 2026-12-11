plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":compiler:psi:psi-api"))
    implementation(project(":compiler:psi:psi-utils"))
    api(project(":analysis:decompiled:decompiler"))
    api(project(":analysis:light-classes-base"))
    implementation(project(":analysis:analysis-api"))
    implementation(intellijCore())
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

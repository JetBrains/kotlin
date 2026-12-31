plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":compiler:util"))
    api(project(":compiler:frontend.common"))
    api(project(":compiler:frontend.common-psi"))
    api(project(":compiler:frontend.common.jvm"))
    api(project(":compiler:resolution.common.jvm"))
    api(project(":core:compiler.common.jvm"))
    api(project(":analysis:light-classes-surface"))
    implementation(project(":analysis:analysis-api"))
    implementation(project(":core:error.handling-psi"))
    compileOnly(intellijCore())
}

sourceSets {
    "main" { projectDefault() }
}

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

dependencies {
    api(project(":core:compiler.common.jvm"))
    api(project(":compiler:config.jvm"))
    api(project(":core:deserialization.common.jvm"))
    implementation(project(":compiler:util"))
    api(libs.intellij.asm)
    api(libs.guava)
}

sourceSets {
    "main" { projectDefault() }
    "test" {}
}

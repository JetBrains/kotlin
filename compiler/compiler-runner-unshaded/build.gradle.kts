description = "Compiler runner + daemon client unshaded"

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
}

dependencies {
    implementation(project(":kotlin-daemon-client"))

    compileOnly(project(":compiler:cli-base"))
    compileOnly(project(":kotlin-preloader"))
    compileOnly(project(":daemon-common"))
    compileOnly(project(":compiler:build-tools:kotlin-build-tools-api"))
    compileOnly(project(":compiler:util"))
}

sourceSets {
    "main" { projectDefault() }
    "test" {}
}

description = "Kotlin Build Report Common"

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
}

dependencies {
    compileOnly(project(":core:util.runtime"))
    compileOnly(project(":compiler:util"))
    compileOnly(project(":kotlin-util-io"))
    compileOnly(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }

    compileOnly(kotlinStdlib())
    implementation(project(":compiler:build-tools:kotlin-build-tools-api"))
    implementation(commonDependency("com.google.code.gson:gson"))
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

publish()

standardPublicJars()

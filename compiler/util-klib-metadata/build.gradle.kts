plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("gradle-plugin-compiler-dependency-configuration")
}

description = "Common klib metadata reader and writer"

dependencies {
    compileOnly(project(":core:descriptors"))

    compileOnly(project(":compiler:config.jvm"))
    compileOnly(project(":core:deserialization.common"))
    compileOnly(project(":core:compiler.common.native"))
    compileOnly(project(":compiler:serialization.common"))
    compileOnly(project(":native:kotlin-native-utils"))
    compileOnly(project(":native:native.config"))

    api(kotlinStdlib())
    api(project(":kotlin-util-io"))
    api(project(":kotlin-util-klib"))
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

publish()

standardPublicJars()

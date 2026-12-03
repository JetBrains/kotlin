plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    application
    id("test-inputs-check")
}

description = "Generates the Kotlin/Native target and host tables from kotlin-native-targets.yaml"

dependencies {
    implementation(project(":generators"))
    implementation(project(":compiler:build-tools:util-kotlinpoet"))
    implementation(libs.jackson.dataformat.yaml)
    implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect"))

    testImplementation(kotlinTest("junit5"))
}

application {
    mainClass.set("org.jetbrains.kotlin.konan.target.generator.MainKt")
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

projectTests {
    testTask {
        addFileProperty(kotlinNativeTargetsFile, "kotlin.native.targets.file")
    }
}

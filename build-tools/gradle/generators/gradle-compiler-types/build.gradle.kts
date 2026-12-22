plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    application
    id("test-inputs-check")
}

dependencies {
    implementation(project(":generators"))
    implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect"))
    implementation(project(":core:util.runtime"))
    implementation(project(":kotlin-stdlib"))

    testImplementation(kotlinTest("junit5"))
}

// ':repo:test-runtime' is added to 'testImplementation' by the project-tests convention
dependencyAnalysis {
    issues {
        onRuntimeOnly {
            exclude(":repo:test-runtime")
        }
    }
}

application {
    mainClass.set("org.jetbrains.kotlin.gradle.generators.compilertypes.MainKt")
}

projectTests {
    testTask()
}

import org.jetbrains.kotlin.build.foreign.registerForeignClassUsageTasks
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("kotlin-git.gradle-build-conventions.foreign-class-usage-checker")
    id("test-inputs-check")
}

dependencies {
    api(kotlinStdlib())
    api(project(":core:error.handling"))

    compileOnly(intellijCorePsiOnly())

    testImplementation(kotlinTest("junit5"))
    testImplementation(intellijCore())
}

kotlin {
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()
}

projectTests {
    testTask()
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

registerForeignClassUsageTasks {
    outputFile = file("api/error-handling-psi-api.foreign")
}

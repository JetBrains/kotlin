plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("test-inputs-check")
}

dependencies {
    api(project(":compiler:frontend.common"))
    api(project(":compiler:psi:psi-api"))
    api(project(":compiler:psi:psi-impl"))
    api(project(":compiler:psi:psi-frontend-utils"))
    implementation(project(":core:error.handling-psi"))
    compileOnly(intellijCorePsiOnly())

    testImplementation(libs.junit.jupiter.api)
    testImplementation(intellijCore())
    testRuntimeOnly(libs.intellij.fastutil)
    testRuntimeOnly(commonDependency("org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm"))
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

projectTests {
    testTask()
}

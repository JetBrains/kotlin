plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("test-inputs-check")
}

dependencies {
    api(project(":compiler:psi:psi-api"))
    api(project(":analysis:stubs"))
    api(project(":core:deserialization.common"))
    api(project(":core:deserialization.common.jvm"))
    implementation(project(":compiler:frontend.common.jvm"))
    implementation(project(":core:compiler.common"))
    implementation(project(":core:compiler.common.jvm"))
    implementation(project(":core:descriptors"))
    implementation(project(":kotlin-util-klib"))
    implementation(project(":kotlin-util-klib-metadata"))
    implementation(project(":core:error.handling-psi"))

    api(intellijCore())

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    testImplementation(testFixtures(project(":compiler:psi:psi-api")))
}

kotlin {
    // The decompiler builds Kotlin PSI and stubs for binary files, so it opts in to all of
    // psi-api's non-public markers (the same list psi-api excludes from its ABI dump)
    // instead of repeating the suppression in every file.
    compilerOptions.optIn.addAll(
        listOf(
            "org.jetbrains.kotlin.psi.KtImplementationDetail",
            "org.jetbrains.kotlin.psi.KtNonPublicApi",
            "org.jetbrains.kotlin.psi.KtIdeApi",
            "org.jetbrains.kotlin.psi.KtExperimentalApi",
            "org.jetbrains.kotlin.psi.KtPlatformInterface",
        )
    )
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

projectTests {
    testCodebaseTask(dumpDirs = emptyList()) {
        // Forward the source-code-update flag (used by the `analysis-api-mark-internal-apis` skill) from a Gradle property to the test JVM.
        val updateSourceCode = "kotlin.analysis.codebaseTest.internalApi.updateSourceCode"
        systemProperty(updateSourceCode, project.providers.gradleProperty(updateSourceCode).orElse("false").get())
    }
}

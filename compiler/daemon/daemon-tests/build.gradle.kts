description = "Kotlin Daemon Tests"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("test-inputs-check")
}

dependencies {
    testImplementation(kotlinStdlib())
    testImplementation(project(":kotlin-daemon"))
    testImplementation(project(":kotlin-daemon-client"))
    testImplementation(project(":kotlin-script-runtime")) // legacy DependenciesResolver test template
    testImplementation(libs.junit.jupiter.api)
    testImplementation(testFixtures(project(":compiler:tests-integration")))
    testImplementation(intellijCore())
    testImplementation(libs.kotlinx.serialization.core)
    testImplementation(libs.kotlinx.serialization.protobuf)
    testRuntimeOnly(project(":compiler:build-tools:kotlin-build-tools-impl"))
    testRuntimeOnly(libs.junit.jupiter.engine)
}

sourceSets {
    "main" {}
    "test" { projectDefault() }
}

projectTests {
    testTask {
        addClasspathProperty(testSourceSet.output.classesDirs, "kotlin.test.script.classpath")
        systemProperty("kotlin.daemon.custom.run.files.path.for.tests", "build/daemon")
    }

    @OptIn(KotlinCompilerDistUsage::class)
    withDist()

    testData(project(":compiler:tests-integration").isolated, "testData/integration/smoke/")
    testData(project(":plugins:scripting:scripting-tests").isolated, "testData/cli/smoke/")
}

tasks.named<org.jetbrains.kotlin.gradle.tasks.AbstractKotlinCompile<*>>("compileTestKotlin").configure {
    friendPaths.from(
        configurations.named("testCompileClasspath").map { configuration ->
            configuration.incoming.artifacts.artifacts.filter { artifact ->
                (artifact.id.componentIdentifier as? ProjectComponentIdentifier)?.projectPath == ":kotlin-daemon"
            }.map { it.file }
        }
    )
}

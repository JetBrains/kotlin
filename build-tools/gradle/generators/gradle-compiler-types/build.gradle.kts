import GeneratorInputKind.RuntimeClasspath

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    application
    id("test-inputs-check")
}

dependencies {
    implementation(project(":generators"))
    implementation(project(":core:names"))
    implementation(project(":core:util.runtime"))
    implementation(project(":core:language.version-settings"))
    implementation(project(":core:language.targets.jvm"))
    implementation(project(":compiler:cli-arguments"))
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

val projectWithTypes = project(":kotlin-gradle-compiler-types").isolated
val generatedTypesDir = projectWithTypes.projectDirectory.dir("src/generated/kotlin")

val generateGradleCompilerTypes by generator(
    "org.jetbrains.kotlin.gradle.generators.compilertypes.MainKt",
    sourceSets.main.get(),
    inputKind = RuntimeClasspath
) {
    description = "Generate Kotlin compiler arguments types Gradle representation"
    args(generatedTypesDir.asFile.absolutePath)
    outputs.dir(generatedTypesDir)
}

projectTests {
    testData(projectWithTypes, "src/generated/kotlin")

    testTask {
        systemProperty("generatedTypesDir", generatedTypesDir.asFile.absolutePath)
    }
}

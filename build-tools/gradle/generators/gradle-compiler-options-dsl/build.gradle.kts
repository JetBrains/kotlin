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
    implementation(project(":core:util.runtime"))
    implementation(project(":core:names"))
    implementation(project(":core:language.version-settings"))
    implementation(project(":core:language.targets.jvm"))
    implementation(project(":kotlin-stdlib"))
    implementation(project(":compiler:arguments"))
    implementation(project(":compiler:arguments.common"))
    implementation(project(":compiler:cli-arguments"))
    implementation(project(":compiler:cli:cli-arguments-generator"))
    implementation(project(":compiler:config.jvm"))
    implementation(project(":kotlin-gradle-compiler-types"))
    implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }

    // BTA arguments classes are loaded by name via reflection
    runtimeOnly(project(":compiler:build-tools:kotlin-build-tools-api"))
    runtimeOnly(project(":compiler:cli-base"))

    testImplementation(kotlinTest("junit5"))
}

application {
    mainClass.set("org.jetbrains.kotlin.gradle.generators.compileroptionsdsl.MainKt")
}

val kgpApiProject = project(":kotlin-gradle-plugin-api").isolated
val kgpProject = project(":kotlin-gradle-plugin").isolated
val kgpApiDir = kgpApiProject.projectDirectory.dir("src/common/kotlin")
val kgpDir = kgpProject.projectDirectory.dir("src/common/kotlin")

val generateGradleOptions by generator(
    "org.jetbrains.kotlin.gradle.generators.compileroptionsdsl.MainKt",
    sourceSets.main.get(),
    inputKind = RuntimeClasspath
) {
    dependsOn(":gradle:generators:gradle-compiler-types:generateGradleCompilerTypes")
    description = "Generate Gradle plugin compiler options DSL"
    // Local copies: the provider must not capture the script object (configuration cache)
    val kgpApiPath = kgpApiDir.asFile.absolutePath
    val kgpPath = kgpDir.asFile.absolutePath
    argumentProviders.add {
        listOf(kgpApiPath, kgpPath)
    }
    outputs.dir(kgpApiDir.dir("org/jetbrains/kotlin/gradle/dsl"))
    outputs.dir(kgpDir.dir("org/jetbrains/kotlin/gradle/dsl"))
    outputs.file(kgpDir.file("org/jetbrains/kotlin/gradle/internal/UnsupportedKotlinLanguageVersionsMetadata.kt"))
}

projectTests {
    testData(kgpApiProject, "src/common/kotlin/org/jetbrains/kotlin/gradle/dsl")
    testData(kgpProject, "src/common/kotlin/org/jetbrains/kotlin/gradle/dsl")
    testData(kgpProject, "src/common/kotlin/org/jetbrains/kotlin/gradle/internal/UnsupportedKotlinLanguageVersionsMetadata.kt")

    testTask {
        systemProperty("kgpApiSrcDir", kgpApiDir.asFile.absolutePath)
        systemProperty("kgpSrcDir", kgpDir.asFile.absolutePath)
    }
}

// ':repo:test-runtime' is added to 'testImplementation' by the project-tests convention
dependencyAnalysis {
    issues {
        onRuntimeOnly {
            exclude(":repo:test-runtime")
        }
    }
}

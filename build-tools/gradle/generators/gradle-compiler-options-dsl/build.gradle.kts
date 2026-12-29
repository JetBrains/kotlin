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
    implementation(project(":kotlin-stdlib"))
    implementation(project(":compiler:arguments"))
    implementation(project(":compiler:cli:cli-arguments-generator"))
    implementation(project(":compiler:cli"))
    implementation(project(":kotlin-gradle-compiler-types"))
    implementation(project(":compiler:build-tools:kotlin-build-tools-api"))
    implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
}

application {
    mainClass.set("org.jetbrains.kotlin.gradle.generators.compileroptionsdsl.MainKt")
}

val kgpApiDir = project(":kotlin-gradle-plugin-api").isolated.projectDirectory.dir("src/common/kotlin")
val kgpDir = project(":kotlin-gradle-plugin").isolated.projectDirectory.dir("src/common/kotlin")

val generateGradleOptions by generator(
    "org.jetbrains.kotlin.gradle.generators.compileroptionsdsl.MainKt",
    sourceSets.main.get(),
    inputKind = RuntimeClasspath
) {
    dependsOn(":gradle:generators:gradle-compiler-types:generateGradleCompilerTypes")
    description = "Generate Gradle plugin compiler options DSL"
    args(kgpApiDir.asFile.absolutePath, kgpDir.asFile.absolutePath)
    outputs.dir(kgpApiDir.dir("org/jetbrains/kotlin/gradle/dsl"))
    outputs.dir(kgpDir.dir("org/jetbrains/kotlin/gradle/dsl"))
}

// ':repo:test-runtime' is added to 'testImplementation' by the project-tests convention
dependencyAnalysis {
    issues {
        onRuntimeOnly {
            exclude(":repo:test-runtime")
        }
    }
}

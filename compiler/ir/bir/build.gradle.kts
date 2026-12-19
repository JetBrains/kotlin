import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("common-configuration")
    kotlin("jvm")
    id("generated-sources")
}

dependencies {
    api(project(":compiler:ir.tree"))
    implementation(project(":core:descriptors"))
    implementation(project(":compiler:util"))
    compileOnly(intellijCore())
}

optInToUnsafeDuringIrConstructionAPI()

sourceSets {
    "main" { projectDefault() }
    "test" {}
}

tasks.withType<KotlinJvmCompile> {
    compilerOptions.allWarningsAsErrors.set(false)
}

generatedSourcesTask(
    taskName = "generateBirTree",
    generatorProject = ":compiler:ir.tree:tree-generator",
    generatorMainClass = "org.jetbrains.kotlin.ir.generator.bir.BirMainKt",
)

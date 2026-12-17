plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("generated-sources")
}

dependencies {
    api(project(":compiler:config"))
    api(project(":core:language.syntax"))
    api(project(":core:source.elements"))

    api(project(":core:deserialization.common"))
    api(project(":compiler:plugin-api"))
    compileOnly(intellijCore())
    compileOnly(libs.guava)
}

sourceSets {
    "main" { projectDefault() }
    "test" {}
}


generatedConfigurationKeys("FrontendConfigurationKeys")

generatedSourcesTask(
    taskName = "generateFeatureToFlagMap",
    generatorProject = ":compiler:frontend.common:feature-to-flag-map-generator",
    generatorMainClass = "org.jetbrains.kotlin.diagnostics.rendering.generator.FeatureToFlagMapGeneratorKt",
)

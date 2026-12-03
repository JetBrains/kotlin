import org.jetbrains.kotlin.build.foreign.registerForeignClassUsageTasks
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("generated-sources")
    id("kotlin-git.gradle-build-conventions.foreign-class-usage-checker")
}

description = "Kotlin/Native targets"

dependencies {
    val coreDepsVersion = libs.versions.kotlin.`for`.gradle.plugins.compilation.get()
    compileOnly(kotlin("stdlib", coreDepsVersion))
}

kotlin {
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()
}

sourceSets {
    "main" { projectDefault() }
    "test" { none() }
}

configureKotlinCompileTasksGradleCompatibility()

// `KonanTarget.kt` is generated from kotlin-native-targets.yaml. See generator/README.md.
generatedKotlinNativeTargetsSources(taskName = "generateKonanTargets", output = "konan-targets")

publish()

standardPublicJars()

registerForeignClassUsageTasks {
    outputFile = file("api/kotlin-konan-targets-api.foreign")
}

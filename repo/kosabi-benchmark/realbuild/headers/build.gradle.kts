plugins {
    kotlin("jvm") version "2.4.21"
    application
}

// -PkotlinCompiler=<version>: the compiler whose parser reads the sources (2.5.0-RC for master sources).
val kotlinCompiler = providers.gradleProperty("kotlinCompiler").getOrElse("2.4.21")

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-compiler:$kotlinCompiler")
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        optIn.addAll(
            "org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi",
            "org.jetbrains.kotlin.K1Deprecation",
            "org.jetbrains.kotlin.CoreEnvironmentDeprecation",
            "org.jetbrains.kotlin.config.CompilerConfiguration.Internals",
        )
    }
}

application { mainClass.set("HeaderKt") }

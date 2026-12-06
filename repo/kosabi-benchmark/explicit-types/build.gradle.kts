/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

plugins {
    kotlin("jvm") version "2.4.21"
    application
}

// -PkotlinCompiler=<version>: the compiler whose parser reads the sources (2.5.0-RC for master sources).
val kotlinCompiler = providers.gradleProperty("kotlinCompiler").getOrElse("2.5.0-RC")

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-compiler:$kotlinCompiler")
    implementation("org.jetbrains.kotlin:kotlin-metadata-jvm:$kotlinCompiler")
    implementation("org.ow2.asm:asm:9.7")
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

application { mainClass.set("ExplicitTypesKt") }

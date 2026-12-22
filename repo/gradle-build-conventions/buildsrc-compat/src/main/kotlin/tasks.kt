/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */


// usages in build scripts are not tracked properly
@file:Suppress("unused")

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.project
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

val kotlinGradlePluginAndItsRequired = arrayOf(
    ":kotlin-assignment",
    ":compose-compiler-gradle-plugin",
    ":kotlin-allopen",
    ":kotlin-noarg",
    ":kotlin-power-assert",
    ":kotlin-sam-with-receiver",
    ":kotlin-lombok",
    ":kotlin-serialization",
    ":kotlin-parcelize-compiler",
    ":kotlin-compiler-embeddable",
    ":native:kotlin-native-utils",
    ":native:kotlin-konan-targets",
    ":kotlin-util-klib",
    ":kotlin-util-io",
    ":kotlin-compiler-runner",
    ":kotlin-daemon-embeddable",
    ":kotlin-daemon-client",
    ":kotlin-gradle-plugins-bom",
    ":kotlin-gradle-plugin-api",
    ":kotlin-gradle-plugin-annotations",
    ":kotlin-gradle-plugin-idea",
    ":kotlin-gradle-plugin-idea-browser-debug",
    ":kotlin-gradle-plugin-idea-proto",
    ":kotlin-import-models",
    ":kotlin-gradle-plugin",
    ":kotlin-tooling-metadata",
    ":kotlin-tooling-core",
    ":kotlin-reflect",
    ":kotlin-test",
    ":kotlin-gradle-subplugin-example",
    ":kotlin-stdlib-common",
    ":kotlin-stdlib",
    ":kotlin-stdlib-jdk7",
    ":kotlin-stdlib-jdk8",
    ":kotlin-dom-api-compat",
    ":kotlin-assignment-compiler-plugin.embeddable",
    ":kotlin-allopen-compiler-plugin.embeddable",
    ":kotlin-noarg-compiler-plugin.embeddable",
    ":kotlin-power-assert-compiler-plugin.embeddable",
    ":kotlin-sam-with-receiver-compiler-plugin.embeddable",
    ":kotlin-lombok-compiler-plugin.embeddable",
    ":kotlinx-serialization-compiler-plugin.embeddable",
    ":kotlin-annotation-processing-embeddable",
    ":plugins:compose-compiler-plugin:compiler",
    ":kotlin-script-runtime",
    ":kotlin-scripting-common",
    ":kotlin-scripting-jvm",
    ":kotlin-scripting-compiler-embeddable",
    ":kotlin-scripting-compiler-impl-embeddable",
    ":native:kotlin-klib-commonizer-embeddable",
    ":native:kotlin-klib-commonizer-api",
    ":native:swift:swift-export-embeddable",
    ":compiler:build-tools:kotlin-build-statistics",
    ":compiler:build-tools:kotlin-build-tools-api",
    ":compiler:build-tools:kotlin-build-tools-impl",
    ":compiler:build-tools:kotlin-build-tools-compat",
    ":compiler:build-tools:kotlin-build-tools-cri-impl",
    ":gradle:fus-statistics-gradle-plugin",
    ":kotlin-util-klib-metadata",
    ":libraries:tools:abi-validation:abi-tools-api",
    ":libraries:tools:abi-validation:abi-tools",
    ":kotlin-metadata-jvm",
    ":gradle:kotlin-gradle-ecosystem-plugin",
    ":kotlin-klib-abi-reader",
    ":js:typescript-export-standalone-embeddable",
)

/**
 * A task of another project for `dependsOn`. Use it instead of a plain task path if the project is nested.
 *
 * With configure-on-demand, Gradle fails to look up a task by path if the parent of its project isn't configured yet.
 * Dependency resolution configures the parents first.
 */
fun Project.taskByPath(path: String): Provider<String> {
    val projectPath = path.substringBeforeLast(":")
    if (projectPath.lastIndexOf(':') <= 0) return provider { path } // Not nested
    val projectDependency = dependencies.project(projectPath).apply { isTransitive = false }
    return configurations.detachedConfiguration(projectDependency).incoming.resolutionResult.rootComponent.map { path }
}

fun Task.dependsOnKotlinGradlePluginInstall() {
    kotlinGradlePluginAndItsRequired.forEach { dependency ->
        dependsOn(project.taskByPath("${dependency}:install"))
    }
    // With enabled Kotlin/Native, ':compiler:build-tools:kotlin-build-tools-impl' depends at runtime
    // on 'kotlin-native-compiler-embeddable' instead of 'kotlin-compiler-embeddable'
    if (project.kotlinBuildProperties.isKotlinNativeEnabled.get()) {
        dependsOn(project.taskByPath(":kotlin-native:prepare:kotlin-native-compiler-embeddable:install"))
    }
}

/**
 * Wires this task to `publish` for every module in
 * [kotlinGradlePluginAndItsRequired] that has such a task. Unlike [dependsOnKotlinGradlePluginInstall],
 * this writes to `<rootProject>/build/repo` (via `KotlinBuildPublishingPlugin`'s `"Maven"` repository)
 * rather than `~/.m2`, so nothing touches `maven.repo.local`.
 *
 * Modules without `KotlinBuildPublishingPlugin` have no `publishAllPublicationsToMavenRepository` task and are skipped silently.
 */
fun Task.dependsOnKotlinGradlePluginPublishToBuildRepo() {
    val publishedMark = project.configurations.detachedConfiguration(
        *kotlinGradlePluginAndItsRequired.map { p ->
            project.dependencies.project(p, configuration = "publishedMark")
        }.toTypedArray())
    inputs.files(publishedMark.incoming.artifactView { lenient(true) }.files)
        .withPropertyName("publishedMarks")
        .withPathSensitivity(PathSensitivity.NONE)
}

fun Task.dependsOnKotlinGradlePluginPublish() {
    val publishedMark = project.configurations.detachedConfiguration(
        *kotlinGradlePluginAndItsRequired.filter {
            // Compose compiler plugin does not assemble with LV 1.9 and should not be a part of the dist bundle for now
            it != ":plugins:compose-compiler-plugin:compiler"
        }.map { p ->
            project.dependencies.project(p, configuration = "publishedMark")
        }.toTypedArray()
    )
    inputs.files(publishedMark.incoming.artifactView { lenient(true) }.files)
        .withPropertyName("publishedMark")
        .withPathSensitivity(PathSensitivity.NONE)
}

fun Test.enableJunit5ExtensionsAutodetection() {
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
}

fun Project.optInTo(annotationFqName: String) {
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions.optIn.add(annotationFqName)
    }
}

fun Project.optInToExperimentalCompilerApi() {
    optInTo("org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
}

fun Project.optInToUnsafeDuringIrConstructionAPI() {
    optInTo("org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI")
}

fun Project.optInToObsoleteDescriptorBasedAPI() {
    optInTo("org.jetbrains.kotlin.ir.ObsoleteDescriptorBasedAPI")
}

fun Project.optInToK1Deprecation() {
    optInTo("org.jetbrains.kotlin.K1Deprecation")
}

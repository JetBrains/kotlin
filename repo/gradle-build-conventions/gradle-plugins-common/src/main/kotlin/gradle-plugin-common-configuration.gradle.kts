/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import plugins.signLibraryPublication

plugins {
    kotlin("jvm")
    `java-gradle-plugin`
    `maven-publish`
    id("com.gradle.plugin-publish")
}

// Enable signing for publications into Gradle Plugin Portal
val signPublication = !version.toString().contains("-SNAPSHOT") &&
        (project.gradle.startParameter.taskNames.contains("publishPlugins") || signLibraryPublication)

configureBuildToolsApiVersionForGradleCompatibility()
applyWorkaroundForKt85412ForTestCompilations()
configureCommonPublicationSettingsForGradle(signPublication)
addBomCheckTask()
extensions.extraProperties["kotlin.stdlib.default.dependency"] = "false"

// common plugin bundle configuration
gradlePlugin {
    website.set("https://kotlinlang.org/")
    vcsUrl.set("https://github.com/jetbrains/kotlin")
    plugins.configureEach {
        tags.add("kotlin")
    }
}

publishing {
    publications {
        withType<MavenPublication>().configureEach {
            when {
                name == "pluginMaven" -> {
                    suppressAllPomMetadataWarnings() // Don't warn about additional published variants
                }
                name.endsWith("PluginMarkerMaven") -> {
                    pom {
                        // https://github.com/gradle/gradle/issues/8754
                        // and https://github.com/gradle/gradle/issues/6155
                        packaging = "pom"
                    }
                }
            }
        }
    }
}

kotlin {
    if (!project.extra.has("repo.tests.skipVersionCatalog")) {
        val libs = project.extensions.getByType<VersionCatalogsExtension>().named("libs")
        @Suppress("DEPRECATION")
        coreLibrariesVersion = libs.findVersion("kotlin.for.gradle.plugins.compilation").get().toString()
    }
}

tasks {
    named("install") {
        dependsOn(named("validatePlugins"))
    }
}

val commonSourceSet = createGradleCommonSourceSet()
reconfigureMainSourcesSetForGradlePlugin(commonSourceSet)
publishShadowedJar(sourceSets[SourceSet.MAIN_SOURCE_SET_NAME], commonSourceSet)

// Disabling this task, so "com.gradle.plugin-publish" will not publish unshadowed jar into Gradle Plugin Portal
// Without it 'jar' task is asked to run by "com.gradle.plugin-publish" even if artifacts are removed. The problem
// is that 'jar' task runs after shadow task plus their outputs has the same name leading to '.jar' file overwrite.
tasks.named("jar") {
    enabled = false
}

createGradlePluginVariants(
    commonSourceSet = commonSourceSet,
    publishShadowedJar = true,
)

disableCoroutinesStacktraceRecoveryInTestsIfGradleEmbeddedStdlibIsInRuntimeClasspath()

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
}
tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.fromTarget("1.8"))
}

val kotlinExtension = extensions.getByType<KotlinBaseExtension>()
kotlinExtension.jvmToolchain {
    languageVersion.set(JavaLanguageVersion.of(8))
}

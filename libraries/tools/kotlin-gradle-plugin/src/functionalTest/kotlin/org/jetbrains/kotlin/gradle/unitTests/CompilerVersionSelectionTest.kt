/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ExternalDependency
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.internal.KOTLIN_BUILD_TOOLS_API_IMPL
import org.jetbrains.kotlin.gradle.internal.KOTLIN_COMPILER_EMBEDDABLE
import org.jetbrains.kotlin.gradle.internal.KOTLIN_MODULE_GROUP
import org.jetbrains.kotlin.gradle.plugin.BUILD_TOOLS_API_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.KotlinApiPlugin
import org.jetbrains.kotlin.gradle.plugin.NATIVE_COMPILER_PLUGIN_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.PLUGIN_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinSharedNativeCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.junit.jupiter.params.ParameterizedTest
import java.io.File
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Configuration-phase counterpart of the former KGP `CompilerVersionChooseIT`: the Build Tools API classpath
 * configuration must pin the compiler implementation to the version chosen via `kotlin.compilerVersion` (the
 * Kotlin plugin version by default). Verified by inspecting the configuration's declared dependency without
 * resolving artifacts. Scenarios that need real dependency resolution (e.g. that a manually added
 * `kotlin-compiler-embeddable` does not override the chosen version) stay in the integration test.
 */
class CompilerVersionSelectionTest {

    @Test
    fun testDefaultCompilerVersionIsThePluginVersion() {
        val project = buildProjectWithJvm()
        project.evaluate()

        assertEquals(
            project.getKotlinPluginVersion(),
            project.buildToolsApiImplStrictVersion(),
        )
    }

    @Test
    fun testCompilerVersionCanBeChangedViaExtension() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerVersion.set("2.0.0")
        project.evaluate()

        assertEquals(
            "2.0.0",
            project.buildToolsApiImplStrictVersion(),
        )
    }

    @Test
    fun testCompilerVersionRespectsTheLastValueSet() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerVersion.set(project.getKotlinPluginVersion())
        project.kotlinJvmExtension.compilerVersion.set("2.0.0")
        project.evaluate()

        assertEquals(
            "2.0.0",
            project.buildToolsApiImplStrictVersion(),
        )
    }

    @Test
    fun testMultiplatformCompilerPluginClasspathsAreAlignedPerPlatform() {
        val project = buildProjectWithMPP(preApplyCode = { propertiesExtension.set("kotlin.native.version", "2.1.0") }) {
            kotlin {
                jvm()
                linuxX64()
                compilerVersion.set("2.0.0")
            }
            addKotlinArtifacts(PLUGIN_CLASSPATH_CONFIGURATION_NAME, "1.0.0")
            addKotlinArtifacts(NATIVE_COMPILER_PLUGIN_CLASSPATH_CONFIGURATION_NAME, "1.0.0")
        }
        project.evaluate()

        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathJvmMain", "2.0.0")
        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathLinuxX64Main", "2.1.0")
    }

    @Test
    fun testSharedNativeCompilerPluginClasspathIsAlignedToNativeVersion() {
        val project = buildProjectWithMPP(preApplyCode = { propertiesExtension.set("kotlin.native.version", "2.1.0") }) {
            kotlin {
                linuxX64()
                linuxArm64()
                compilerVersion.set("2.0.0")
            }
            addKotlinArtifacts(PLUGIN_CLASSPATH_CONFIGURATION_NAME, "1.0.0")
        }
        project.evaluate()

        val linuxMain = project.multiplatformExtension.metadata().compilations.getByName("linuxMain")
        assertTrue(linuxMain is KotlinSharedNativeCompilation)
        project.assertKotlinArtifactsVersion(
            linuxMain.internal.configurations.pluginConfiguration.name,
            "2.1.0"
        )
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun testCompilerPluginClasspathAlignmentCanBeToggled(alignmentEnabled: Boolean) {
        val project = buildProjectWithJvm(
            preApplyCode = {
                propertiesExtension.set(
                    PropertiesProvider.PropertyNames.KOTLIN_ALIGN_COMPILER_PLUGIN_CLASSPATH_VERSIONS,
                    alignmentEnabled.toString()
                )
            }
        ) {
            kotlinJvmExtension.compilerVersion.set("2.0.0")
            addKotlinArtifacts(PLUGIN_CLASSPATH_CONFIGURATION_NAME, "1.0.0")
        }
        project.evaluate()

        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathMain", if (alignmentEnabled) "2.0.0" else "1.0.0")
    }

    @Test
    fun testAlignmentOptOutKeepsProjectDependencies() {
        val pluginProject = buildProject {
            group = KOTLIN_MODULE_GROUP
            plugins.apply("java-library")
        }
        val project = buildProjectWithJvm(
            { withParent(pluginProject) },
            preApplyCode = {
                propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_ALIGN_COMPILER_PLUGIN_CLASSPATH_VERSIONS, "false")
            },
        ) {
            dependencies.add(PLUGIN_CLASSPATH_CONFIGURATION_NAME, dependencies.project(mapOf("path" to pluginProject.path)))
        }
        project.evaluate()

        project.assertProjectDependencyResolved("kotlinCompilerPluginClasspathMain", pluginProject.path)
    }

    @Test
    fun testAlignmentKeepsNonKotlinProjectDependencies() {
        val pluginProject = buildProject {
            group = "com.example"
            plugins.apply("java-library")
        }
        val project = buildProjectWithJvm({ withParent(pluginProject) }) {
            kotlinJvmExtension.compilerVersion.set("2.0.0")
            addKotlinArtifacts(PLUGIN_CLASSPATH_CONFIGURATION_NAME, "1.0.0")
            dependencies.add(PLUGIN_CLASSPATH_CONFIGURATION_NAME, dependencies.project(mapOf("path" to pluginProject.path)))
        }
        project.evaluate()

        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathMain", "2.0.0")
        project.assertProjectDependencyResolved("kotlinCompilerPluginClasspathMain", pluginProject.path)
    }

    @Test
    fun testApiPluginCompilerPluginsAreAlignedToPluginVersion() {
        val project = buildProject {}
        val apiPlugin = project.plugins.apply(KotlinApiPlugin::class.java)
        apiPlugin.addCompilerPluginDependency(project.provider { "$KOTLIN_MODULE_GROUP:$KAPT_EMBEDDABLE:1.0.0" })
        project.evaluate()

        val compilerPlugins = apiPlugin.getCompilerPlugins() as Configuration
        project.assertKotlinArtifactsVersion(compilerPlugins.name, project.getKotlinPluginVersion(), listOf(KAPT_EMBEDDABLE))
    }

    @Test
    fun testTransitiveKotlinDependencyOfCompilerPluginIsAlignedToCompilerVersion() {
        val project = buildProjectWithJvm {
            kotlinJvmExtension.compilerVersion.set("2.0.0")
            repositories.maven { it.url = writeFakeCompilerPluginRepository().toURI() }
            dependencies.add(PLUGIN_CLASSPATH_CONFIGURATION_NAME, "$FAKE_PLUGIN_GROUP:$FAKE_PLUGIN_NAME:1.0")
        }
        project.evaluate()

        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathMain", "2.0.0", listOf(KOTLIN_SCRIPTING_COMMON))
    }

    private fun Project.writeFakeCompilerPluginRepository(): File {
        val repository = projectDir.resolve("fake-repo")
        val pluginDir = repository.resolve("$FAKE_PLUGIN_GROUP/$FAKE_PLUGIN_NAME/1.0").apply { mkdirs() }
        pluginDir.resolve("$FAKE_PLUGIN_NAME-1.0.pom").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0">
                <modelVersion>4.0.0</modelVersion>
                <groupId>$FAKE_PLUGIN_GROUP</groupId>
                <artifactId>$FAKE_PLUGIN_NAME</artifactId>
                <version>1.0</version>
                <dependencies>
                    <dependency>
                        <groupId>$KOTLIN_MODULE_GROUP</groupId>
                        <artifactId>$KOTLIN_SCRIPTING_COMMON</artifactId>
                        <version>1.0.0</version>
                    </dependency>
                </dependencies>
            </project>
            """.trimIndent()
        )
        return repository
    }

    private fun Project.addKotlinArtifacts(configurationName: String, version: String) {
        KOTLIN_ARTIFACTS.forEach { dependencies.add(configurationName, "$KOTLIN_MODULE_GROUP:$it:$version") }
    }

    private fun Project.assertKotlinArtifactsVersion(
        configurationName: String,
        expectedVersion: String,
        modules: List<String> = KOTLIN_ARTIFACTS,
    ) {
        val attemptedVersions = configurations
            .getByName(configurationName)
            .incoming
            .resolutionResult
            .allDependencies
            .asSequence()
            .filterIsInstance<UnresolvedDependencyResult>()
            .map { it.attempted }
            .filterIsInstance<ModuleComponentSelector>()
            .filter { it.group == KOTLIN_MODULE_GROUP && it.module in modules }
            .associate { it.module to it.version }
        assertEquals(modules.associateWith { expectedVersion }, attemptedVersions)
    }

    private fun Project.assertProjectDependencyResolved(configurationName: String, projectPath: String) {
        val resolvedComponents = configurations.getByName(configurationName).incoming.resolutionResult.allComponents
        assertTrue(resolvedComponents.any { (it.id as? ProjectComponentIdentifier)?.projectPath == projectPath })
    }

    private fun Project.buildToolsApiImplStrictVersion(): String {
        val implDependency = configurations
            .getByName(BUILD_TOOLS_API_CLASSPATH_CONFIGURATION_NAME)
            .incoming
            .dependencies
            .single { it.group == KOTLIN_MODULE_GROUP && it.name == KOTLIN_BUILD_TOOLS_API_IMPL }
        return (implDependency as ExternalDependency).versionConstraint.strictVersion
    }

    private companion object {
        val KOTLIN_ARTIFACTS = listOf(KOTLIN_COMPILER_EMBEDDABLE, KOTLIN_BUILD_TOOLS_API_IMPL)
        const val KAPT_EMBEDDABLE = "kotlin-annotation-processing-embeddable"
        const val KOTLIN_SCRIPTING_COMMON = "kotlin-scripting-common"
        const val FAKE_PLUGIN_GROUP = "test"
        const val FAKE_PLUGIN_NAME = "fake-compiler-plugin"
    }
}

/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.api.artifacts.ExternalDependency
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.internal.KOTLIN_BUILD_TOOLS_API_IMPL
import org.jetbrains.kotlin.gradle.internal.KOTLIN_COMPILER_EMBEDDABLE
import org.jetbrains.kotlin.gradle.internal.KOTLIN_MODULE_GROUP
import org.jetbrains.kotlin.gradle.plugin.BUILD_TOOLS_API_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.NATIVE_COMPILER_PLUGIN_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.PLUGIN_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.gradle.utils.lowerCamelCaseName
import org.junit.jupiter.params.ParameterizedTest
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
        val project = buildProjectWithMPP {
            kotlin {
                jvm()
                linuxX64()
                compilerVersion.set("2.0.0")
            }
            addKotlinArtifacts(PLUGIN_CLASSPATH_CONFIGURATION_NAME)
            addKotlinArtifacts(NATIVE_COMPILER_PLUGIN_CLASSPATH_CONFIGURATION_NAME)
        }
        project.evaluate()

        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathJvmMain", "2.0.0")
        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathLinuxX64Main", project.getKotlinPluginVersion())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun testCompilerPluginClasspathAlignmentCanBeToggled(alignmentEnabled: Boolean) {
        val project = buildProjectWithJvm(
            preApplyCode = {
                propertiesExtension.set(
                    PropertiesProvider.PropertyNames.KOTLIN_ALIGN_COMPILER_CLASSPATH_VERSIONS,
                    alignmentEnabled.toString()
                )
            }
        ) {
            kotlinJvmExtension.compilerVersion.set("2.0.0")
            addKotlinArtifacts(PLUGIN_CLASSPATH_CONFIGURATION_NAME)
        }
        project.evaluate()

        project.assertKotlinArtifactsVersion("kotlinCompilerPluginClasspathMain", if (alignmentEnabled) "2.0.0" else "1.0.0")
    }

    @Test
    fun testAlignmentSkipsProjectDependencies() {
        val pluginProject = buildProject {
            group = KOTLIN_MODULE_GROUP
            plugins.apply("java-library")
        }
        val project = buildProjectWithJvm({ withParent(pluginProject) }) {
            dependencies.add(PLUGIN_CLASSPATH_CONFIGURATION_NAME, dependencies.project(mapOf("path" to pluginProject.path)))
        }
        project.evaluate()

        val resolvedComponents = project.configurations.getByName(lowerCamelCaseName(PLUGIN_CLASSPATH_CONFIGURATION_NAME, "main"))
            .incoming.resolutionResult.allComponents
        assertTrue(resolvedComponents.any { (it.id as? ProjectComponentIdentifier)?.projectPath == pluginProject.path })
    }

    private fun Project.addKotlinArtifacts(configurationName: String) {
        KOTLIN_ARTIFACTS.forEach { dependencies.add(configurationName, "$KOTLIN_MODULE_GROUP:$it:1.0.0") }
    }

    private fun Project.assertKotlinArtifactsVersion(configurationName: String, expectedVersion: String) {
        val attemptedVersions = configurations
            .getByName(configurationName)
            .incoming
            .resolutionResult
            .allDependencies
            .filterIsInstance<UnresolvedDependencyResult>()
            .map { it.attempted }
            .filterIsInstance<ModuleComponentSelector>()
            .filter { it.group == KOTLIN_MODULE_GROUP && it.module in KOTLIN_ARTIFACTS }
            .associate { it.module to it.version }
        assertEquals(KOTLIN_ARTIFACTS.associateWith { expectedVersion }, attemptedVersions)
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
    }
}

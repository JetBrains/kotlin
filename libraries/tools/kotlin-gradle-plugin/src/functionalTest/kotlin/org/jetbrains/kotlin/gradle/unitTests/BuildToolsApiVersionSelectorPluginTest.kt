/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.api.artifacts.ExternalDependency
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.internal.KOTLIN_BUILD_TOOLS_API_IMPL
import org.jetbrains.kotlin.gradle.internal.KOTLIN_MODULE_GROUP
import org.jetbrains.kotlin.gradle.plugin.BUILD_TOOLS_API_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.PLUGIN_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.buildtoolsapi.BuildToolsApiVersionExtension
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * KT-91738 prototype: [BuildToolsApiVersionSelectorPlugin] lets a build pick the compiler version through
 * a plugin applied before `kotlin("jvm")`, instead of through `kotlin { compilerVersion.set(...) }`.
 */
class BuildToolsApiVersionSelectorPluginTest {

    @Test
    fun testVersionSetThroughTheNewPluginBecomesTheEffectiveCompilerVersion() {
        val project = buildProjectWithBuildToolsApiVersionPlugin {
            extensions.getByType(BuildToolsApiVersionExtension::class.java).version.set("2.0.0")
        }
        project.evaluate()

        assertEquals("2.0.0", project.buildToolsApiImplStrictVersion())
        assertEquals("2.0.0", project.kotlinJvmExtension.compilerVersion.get())
    }

    @Test
    fun testWithoutAnExplicitVersionBehaviorIsUnchanged() {
        val pluginDefault = buildProjectWithBuildToolsApiVersionPlugin {}
        pluginDefault.evaluate()

        val noPlugin = buildProjectWithJvm()
        noPlugin.evaluate()

        assertEquals(noPlugin.buildToolsApiImplStrictVersion(), pluginDefault.buildToolsApiImplStrictVersion())
        assertEquals(pluginDefault.getKotlinPluginVersion(), pluginDefault.buildToolsApiImplStrictVersion())
    }

    @Test
    fun testVersionIsPinnedOnThePerCompilationPluginClasspathConfiguration() {
        val project = buildProjectWithBuildToolsApiVersionPlugin {
            extensions.getByType(BuildToolsApiVersionExtension::class.java).version.set("2.0.0")
        }
        // A compiler plugin dependency unrelated to `compilerVersion`'s own plumbing (unlike the
        // built-in scripting subplugin, whose version already tracks `compilerVersion` through a
        // different path), declared at a version that the selector must override.
        project.dependencies.add(PLUGIN_CLASSPATH_CONFIGURATION_NAME + "Main", "$KOTLIN_MODULE_GROUP:some-compiler-plugin:1.0.0")
        project.evaluate()

        assertEquals("2.0.0", project.attemptedPluginClasspathVersion("some-compiler-plugin"))
    }

    private fun buildProjectWithBuildToolsApiVersionPlugin(configureExtension: Project.() -> Unit) =
        buildProjectWithJvm(preApplyCode = {
            project.plugins.apply("org.jetbrains.kotlin.build-tools-api-version")
            configureExtension()
        })

    private fun Project.buildToolsApiImplStrictVersion(): String {
        val implDependency = configurations
            .getByName(BUILD_TOOLS_API_CLASSPATH_CONFIGURATION_NAME)
            .incoming
            .dependencies
            .single { it.group == KOTLIN_MODULE_GROUP && it.name == KOTLIN_BUILD_TOOLS_API_IMPL }
        return (implDependency as ExternalDependency).versionConstraint.strictVersion
    }

    /**
     * There is no repository configured in these unit test projects, so this never resolves the dependency's
     * artifacts; it only reports the version that [BuildToolsApiVersionSelectorPlugin]'s `resolutionStrategy`
     * substituted in before resolution failed to find it, proving the pin reached this configuration.
     */
    private fun Project.attemptedPluginClasspathVersion(dependencyName: String): String {
        val pluginClasspathMain = configurations.getByName(PLUGIN_CLASSPATH_CONFIGURATION_NAME + "Main")
        return pluginClasspathMain
            .incoming
            .resolutionResult
            .allDependencies
            .filterIsInstance<UnresolvedDependencyResult>()
            .map { it.attempted }
            .filterIsInstance<ModuleComponentSelector>()
            .single { it.group == KOTLIN_MODULE_GROUP && it.module == dependencyName }
            .version
    }
}

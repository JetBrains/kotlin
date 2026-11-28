/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.api.artifacts.ExternalDependency
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.internal.KOTLIN_BUILD_TOOLS_API_IMPL
import org.jetbrains.kotlin.gradle.internal.KOTLIN_MODULE_GROUP
import org.jetbrains.kotlin.gradle.plugin.BUILD_TOOLS_API_CLASSPATH_CONFIGURATION_NAME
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
}

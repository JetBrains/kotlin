/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.apache.maven.plugin.MojoExecution
import org.apache.maven.project.MavenProject
import org.codehaus.plexus.util.xml.Xpp3Dom
import org.jetbrains.kotlin.test.AllOpenSettings
import org.jetbrains.kotlin.test.DataFrameSettings
import org.jetbrains.kotlin.test.JpaSettings
import org.jetbrains.kotlin.test.LombokSettings
import org.jetbrains.kotlin.test.NoArgSettings
import org.jetbrains.kotlin.test.PowerAssertSettings
import org.jetbrains.kotlin.test.SamWithReceiverSettings
import org.jetbrains.kotlin.test.SerializationSettings
import org.jetbrains.kotlin.test.SpringSettings
import kotlin.test.*

class CompilerPluginSettingsTest {

    private fun extension(pluginId: String): KotlinMavenPluginExtension = object : KotlinMavenPluginExtension {
        override fun isApplicable(project: MavenProject, execution: MojoExecution) = true
        override fun getCompilerPluginId() = pluginId
        override fun getPluginOptions(project: MavenProject, execution: MojoExecution): List<PluginOption> =
            emptyList()
    }

    private fun renderedOptions(settings: CompilerPluginSettings, pluginId: String): List<String> =
        settings.toPluginOptions(extension(pluginId)).map { it.toString() }

    private fun dom(name: String, vararg children: Pair<String, String>): Xpp3Dom =
        Xpp3Dom(name).apply {
            for ((childName, value) in children) {
                addChild(Xpp3Dom(childName).also { it.setValue(value) })
            }
        }

    @Test
    fun `all-open settings - repeated annotations and preset become plugin options`() {
        val settings = AllOpenSettings().apply {
            annotation = listOf("test.Open", "test.AlsoOpen")
            preset = "my-preset"
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.allopen:annotation=test.Open",
                "plugin:org.jetbrains.kotlin.allopen:annotation=test.AlsoOpen",
                "plugin:org.jetbrains.kotlin.allopen:preset=my-preset",
            ),
            renderedOptions(settings, "org.jetbrains.kotlin.allopen")
        )
    }

    @Test
    fun `spring settings - extra annotations become all-open plugin options`() {
        val settings = SpringSettings().apply {
            annotation = listOf("test.Extra")
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.allopen:annotation=test.Extra"),
            renderedOptions(settings, "org.jetbrains.kotlin.allopen")
        )
    }

    @Test
    fun `no-arg settings - annotations, preset and invokeInitializers become plugin options`() {
        val settings = NoArgSettings().apply {
            annotation = listOf("test.NoArg")
            preset = "my-preset"
            invokeInitializers = true
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.noarg:annotation=test.NoArg",
                "plugin:org.jetbrains.kotlin.noarg:preset=my-preset",
                "plugin:org.jetbrains.kotlin.noarg:invokeInitializers=true",
            ),
            renderedOptions(settings, "org.jetbrains.kotlin.noarg")
        )
    }

    @Test
    fun `jpa settings - extra annotations become no-arg plugin options`() {
        val settings = JpaSettings().apply {
            annotation = listOf("test.Extra")
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.noarg:annotation=test.Extra"),
            renderedOptions(settings, "org.jetbrains.kotlin.noarg")
        )
    }

    @Test
    fun `sam-with-receiver settings - annotations and preset become plugin options`() {
        val settings = SamWithReceiverSettings().apply {
            annotation = listOf("lib.SamWithReceiver")
            preset = "my-preset"
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.samWithReceiver:annotation=lib.SamWithReceiver",
                "plugin:org.jetbrains.kotlin.samWithReceiver:preset=my-preset",
            ),
            renderedOptions(settings, "org.jetbrains.kotlin.samWithReceiver")
        )
    }

    @Test
    fun `lombok settings - config path becomes a plugin option`() {
        val settings = LombokSettings().apply {
            config = "/project/lombok.config"
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.plugin.lombok:config=/project/lombok.config"),
            renderedOptions(settings, "org.jetbrains.kotlin.plugin.lombok")
        )
    }

    @Test
    fun `power-assert settings - repeated functions become plugin options`() {
        val settings = PowerAssertSettings().apply {
            function = listOf("kotlin.assert", "org.example.assertFancy")
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert",
                "plugin:org.jetbrains.kotlin.powerassert:function=org.example.assertFancy",
            ),
            renderedOptions(settings, "org.jetbrains.kotlin.powerassert")
        )
    }

    @Test
    fun `kotlinx-serialization settings - no options`() {
        assertTrue(
            renderedOptions(SerializationSettings(), "org.jetbrains.kotlin.plugin.serialization").isEmpty()
        )
    }

    @Test
    fun `kotlin-dataframe settings - flags and schemas path become plugin options`() {
        val settings = DataFrameSettings().apply {
            disableTopLevelExtensionProperties = true
            schemasPath = "/project/schemas"
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.dataframe:disableTopLevelExtensionProperties=true",
                "plugin:org.jetbrains.kotlin.dataframe:schemasPath=/project/schemas",
            ),
            renderedOptions(settings, "org.jetbrains.kotlin.dataframe")
        )
    }

    @Test
    fun `getConfiguredExtensionTags - recognizes marker tags and tags with children, ignores other elements`() {
        val configuration = dom(
            "configuration",
        ).apply {
            addChild(dom("all-open", "annotation" to "test.Open"))
            addChild(dom("spring"))
            addChild(dom("sourceDirs", "sourceDir" to "src/main/kotlin"))
            addChild(dom("compilerPlugins", "plugin" to "no-arg"))
        }

        assertEquals(
            setOf("all-open", "spring"),
            KotlinCompileMojoBase.getConfiguredExtensionTags(configuration)
        )
    }

    @Test
    fun `getConfiguredExtensionTags - null configuration returns no tags`() {
        assertTrue(KotlinCompileMojoBase.getConfiguredExtensionTags(null).isEmpty())
    }
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.codehaus.plexus.util.xml.Xpp3Dom
import java.util.stream.Collectors
import kotlin.test.*

import org.jetbrains.kotlin.maven.CompilerPluginSettings.*

class CompilerPluginSettingsTest {

    private fun renderedOptions(settings: CompilerPluginSettings): List<String> =
        settings.toPluginOptions().map { it.toString() }

    @Test
    fun `allOpen settings - annotations and presets become all-open plugin options`() {
        val settings = AllOpenSettings().apply {
            annotations = listOf("test.Open", "test.AlsoOpen")
            presets = listOf("spring", "jpa")
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.allopen:annotation=test.Open",
                "plugin:org.jetbrains.kotlin.allopen:annotation=test.AlsoOpen",
                "plugin:org.jetbrains.kotlin.allopen:preset=spring",
                "plugin:org.jetbrains.kotlin.allopen:preset=jpa",
            ),
            renderedOptions(settings)
        )
    }

    @Test
    fun `noArg settings - annotations, presets and invokeInitializers become no-arg plugin options`() {
        val settings = NoArgSettings().apply {
            annotations = listOf("test.NoArg")
            presets = listOf("jpa")
            invokeInitializers = true
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.noarg:annotation=test.NoArg",
                "plugin:org.jetbrains.kotlin.noarg:preset=jpa",
                "plugin:org.jetbrains.kotlin.noarg:invokeInitializers=true",
            ),
            renderedOptions(settings)
        )
    }

    @Test
    fun `noArg settings - explicitly configured false is still rendered`() {
        val settings = NoArgSettings().apply {
            annotations = listOf("test.NoArg")
            invokeInitializers = false
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.noarg:annotation=test.NoArg",
                "plugin:org.jetbrains.kotlin.noarg:invokeInitializers=false",
            ),
            renderedOptions(settings)
        )
    }

    @Test
    fun `samWithReceiver settings - annotations become sam-with-receiver plugin options`() {
        val settings = SamWithReceiverSettings().apply {
            annotations = listOf("test.SamWithReceiver")
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.samWithReceiver:annotation=test.SamWithReceiver"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `lombok settings - config becomes a lombok plugin option`() {
        val settings = LombokSettings().apply {
            config = "/project/lombok.config"
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.lombok:config=/project/lombok.config"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `powerAssert settings - functions become power-assert plugin options`() {
        val settings = PowerAssertSettings().apply {
            functions = listOf("kotlin.assert", "kotlin.test.assertTrue")
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert",
                "plugin:org.jetbrains.kotlin.powerassert:function=kotlin.test.assertTrue",
            ),
            renderedOptions(settings)
        )
    }

    @Test
    fun `powerAssert settings - functions default to kotlin assert when not configured`() {
        val settings = PowerAssertSettings()

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `powerAssert settings - functions default to kotlin assert when empty`() {
        val settings = PowerAssertSettings().apply {
            functions = emptyList()
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `powerAssert settings - manually configured kotlin assert is not duplicated`() {
        val settings = PowerAssertSettings().apply {
            functions = listOf("kotlin.assert")
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `powerAssert settings - explicitly configured functions replace the default`() {
        val settings = PowerAssertSettings().apply {
            functions = listOf("kotlin.test.assertTrue")
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.powerassert:function=kotlin.test.assertTrue"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `powerAssert settings - addRuntimeDependency is not a compiler plugin option`() {
        val settings = PowerAssertSettings().apply {
            functions = listOf("kotlin.assert")
            addRuntimeDependency = false
        }

        assertEquals(
            listOf("plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert"),
            renderedOptions(settings)
        )
    }

    @Test
    fun `dataframe settings - options become dataframe plugin options`() {
        val settings = DataFrameSettings().apply {
            disableTopLevelExtensionProperties = true
            schemasPath = "/project/schemas"
        }

        assertEquals(
            listOf(
                "plugin:org.jetbrains.kotlin.dataframe:disableTopLevelExtensionProperties=true",
                "plugin:org.jetbrains.kotlin.dataframe:schemasPath=/project/schemas",
            ),
            renderedOptions(settings)
        )
    }

    @Test
    fun `empty settings render no options`() {
        for (settings in listOf(
            AllOpenSettings(),
            SpringSettings(),
            NoArgSettings(),
            JpaSettings(),
            SamWithReceiverSettings(),
            LombokSettings(),
            SerializationSettings(),
            DataFrameSettings(),
        )) {
            assertEquals(emptyList(), renderedOptions(settings), "${settings.javaClass.simpleName} should render no options")
        }
    }

    @Test
    fun `every bundled plugin has a distinct settings DSL tag`() {
        assertEquals(
            listOf("allOpen", "spring", "noArg", "jpa", "dataframe", "lombok", "powerAssert", "samWithReceiver", "serialization"),
            KotlinCompilerPlugin.values().map { it.dslTagName }
        )
    }

    @Test
    fun `dslConfiguredPluginNames - empty tags enable plugins`() {
        val configuration = dom("configuration") {
            addChild(dom("spring"))
            addChild(dom("jpa"))
        }

        assertEquals(
            listOf("spring", "jpa"),
            KotlinCompilerPlugin.dslConfiguredPluginNames(configuration).collect(Collectors.toList())
        )
    }

    @Test
    fun `dslConfiguredPluginNames - populated tags enable plugins`() {
        val configuration = dom("configuration") {
            addChild(
                dom("allOpen") {
                    addChild(dom("annotations") { addChild(dom("annotation", "test.Open")) })
                }
            )
        }

        assertEquals(
            listOf("all-open"),
            KotlinCompilerPlugin.dslConfiguredPluginNames(configuration).collect(Collectors.toList())
        )
    }

    @Test
    fun `dslConfiguredPluginNames - legacy and unknown tags are ignored`() {
        val configuration = dom("configuration") {
            addChild(dom("compilerPlugins") { addChild(dom("plugin", "all-open")) })
            addChild(dom("pluginOptions"))
            addChild(dom("not-a-plugin-tag"))
        }

        assertEquals(emptyList(), KotlinCompilerPlugin.dslConfiguredPluginNames(configuration).collect(Collectors.toList()))
    }

    @Test
    fun `dslConfiguredPluginNames - null and non-DOM configurations enable nothing`() {
        assertEquals(emptyList(), KotlinCompilerPlugin.dslConfiguredPluginNames(null).collect(Collectors.toList()))
        assertEquals(emptyList(), KotlinCompilerPlugin.dslConfiguredPluginNames("not-a-dom").collect(Collectors.toList()))
    }

    private fun dom(name: String, value: String? = null, children: Xpp3Dom.() -> Unit = {}): Xpp3Dom =
        Xpp3Dom(name).apply {
            value?.let(::setValue)
            children()
        }
}

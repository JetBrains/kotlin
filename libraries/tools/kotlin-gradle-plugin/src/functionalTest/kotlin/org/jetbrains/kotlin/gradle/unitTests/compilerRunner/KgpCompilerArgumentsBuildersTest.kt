/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalCompilerArgument::class, DelicateBuildToolsApi::class)

package org.jetbrains.kotlin.gradle.unitTests.compilerRunner

import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmCompilerLinkingArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JsCompilerKlibArguments
import org.jetbrains.kotlin.buildtools.api.arguments.JsCompilerLinkingArguments
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.WasmCompilerKlibArguments
import org.jetbrains.kotlin.buildtools.api.arguments.WasmCompilerLinkingArguments
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JsModuleKind
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmTarget
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentValue
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJsKlibArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJsLinkingArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJvmCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpWasmKlibArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpWasmLinkingArgumentsBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class KgpCompilerArgumentsBuildersTest {

    @Test
    fun `set values are readable via BTA builder interfaces`() {
        val kgpArguments = KgpJvmCompilerArgumentsBuilder()
        val arguments: JvmCompilerArguments.Builder = kgpArguments
        arguments[CommonToolArguments.VERBOSE] = true
        arguments[CommonCompilerArguments.LANGUAGE_VERSION] = KotlinVersion.V2_3
        arguments[JvmCompilerArguments.JVM_TARGET] = JvmTarget.JVM_17
        arguments[JvmCompilerArguments.CLASSPATH] = listOf(Paths.get("/a.jar"), Paths.get("/b.jar"))
        arguments[JvmCompilerArguments.MODULE_NAME] = null

        assertEquals(true, arguments[CommonToolArguments.VERBOSE])
        assertEquals(KotlinVersion.V2_3, arguments[CommonCompilerArguments.LANGUAGE_VERSION])
        assertEquals(JvmTarget.JVM_17, arguments[JvmCompilerArguments.JVM_TARGET])
        assertEquals(listOf(Paths.get("/a.jar"), Paths.get("/b.jar")), arguments[JvmCompilerArguments.CLASSPATH])
        assertEquals(null, arguments[JvmCompilerArguments.MODULE_NAME])
        assertTrue(kgpArguments.isSet(JvmCompilerArguments.MODULE_NAME))
    }

    @Test
    fun `reading an argument that was not set fails`() {
        val arguments = KgpJvmCompilerArgumentsBuilder()

        assertFalse(arguments.isSet(CommonToolArguments.WERROR))
        assertFailsWith<IllegalStateException> { arguments[CommonToolArguments.WERROR] }
    }

    @Test
    fun `last value set for a key wins and keeps the original order`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[JvmCompilerArguments.MODULE_NAME] = "first"
            this[CommonToolArguments.VERBOSE] = true
            this[JvmCompilerArguments.MODULE_NAME] = "second"
        }

        assertEquals("second", arguments[JvmCompilerArguments.MODULE_NAME])
        assertEquals(listOf("MODULE_NAME", "VERBOSE"), arguments.typedValues.keys.toList())
    }

    @Test
    fun `arguments of a level outside of the arguments hierarchy are rejected`() {
        val jsKlib = KgpJsKlibArgumentsBuilder()

        assertFailsWith<IllegalArgumentException> {
            // the JS klib builder shares the JS and Wasm base class implementing the linking builders as well
            jsKlib[CommonJsAndWasmCompilerLinkingArguments.X_IR_DCE] = true
        }
    }

    @Test
    fun `builders of different compilation kinds are not equal`() {
        val klib = KgpJsKlibArgumentsBuilder().apply { this[CommonToolArguments.WERROR] = true }
        val linking = KgpJsLinkingArgumentsBuilder().apply { this[CommonToolArguments.WERROR] = true }

        assertNotEquals<Any>(klib, linking)
        assertEquals<Any>(klib, KgpJsKlibArgumentsBuilder().apply { this[CommonToolArguments.WERROR] = true })
    }

    @Test
    fun `klib and linking builders are distinct types`() {
        assertIs<JsCompilerKlibArguments.Builder>(KgpJsKlibArgumentsBuilder())
        assertIsNot<JsCompilerLinkingArguments.Builder>(KgpJsKlibArgumentsBuilder())
        assertIs<JsCompilerLinkingArguments.Builder>(KgpJsLinkingArgumentsBuilder())
        assertIsNot<JsCompilerKlibArguments.Builder>(KgpJsLinkingArgumentsBuilder())

        assertIs<WasmCompilerKlibArguments.Builder>(KgpWasmKlibArgumentsBuilder())
        assertIsNot<WasmCompilerLinkingArguments.Builder>(KgpWasmKlibArgumentsBuilder())
        assertIs<WasmCompilerLinkingArguments.Builder>(KgpWasmLinkingArgumentsBuilder())
        assertIsNot<WasmCompilerKlibArguments.Builder>(KgpWasmLinkingArgumentsBuilder())
    }

    @Test
    fun `arguments survive Java serialization`() {
        val arguments = KgpJsLinkingArgumentsBuilder().apply {
            this[CommonToolArguments.WERROR] = true
            this[CommonJsAndWasmArguments.LIBRARIES] = listOf(Paths.get("/lib.klib"))
            this[JsCompilerLinkingArguments.MODULE_KIND] = JsModuleKind.ES
        }

        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(arguments) } }.toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as JsCompilerLinkingArguments.Builder

        assertEquals(arguments, restored)
        assertEquals(JsModuleKind.ES, restored[JsCompilerLinkingArguments.MODULE_KIND])
        assertEquals(listOf(Paths.get("/lib.klib")), restored[CommonJsAndWasmArguments.LIBRARIES])
    }

    @Test
    fun `building immutable arguments is not supported`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply { this[CommonToolArguments.VERBOSE] = true }

        assertFailsWith<UnsupportedOperationException> { arguments.build() }
    }

    @Test
    fun `command-line arguments are recorded without parsing and concatenated`() {
        val arguments = KgpJvmCompilerArgumentsBuilder()
        val passed = mutableListOf("-Xfoo", "-Xbar=1")

        arguments.applyCommandLineArguments(passed)
        arguments.applyCommandLineArguments(emptyList())
        arguments.applyCommandLineArguments(listOf("-Xbaz"))
        passed += "-Xmutated"

        assertEquals(listOf("-Xfoo", "-Xbar=1", "-Xbaz"), arguments.commandLineArguments)
        assertEquals(emptyMap(), arguments.typedValues)
    }

    @Test
    fun `recorded command-line arguments can be replaced`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[CommonToolArguments.VERBOSE] = true
            applyCommandLineArguments(listOf("-Xfoo", "-Xbar"))
        }

        arguments.replaceCommandLineArguments(listOf("-Xbaz"))

        assertEquals(listOf("-Xbaz"), arguments.commandLineArguments)
        assertEquals(true, arguments[CommonToolArguments.VERBOSE])
    }

    @Test
    fun `command-line arguments take part in equality and serialization`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply { applyCommandLineArguments(listOf("-Xfoo")) }

        assertEquals(arguments, KgpJvmCompilerArgumentsBuilder().apply { applyCommandLineArguments(listOf("-Xfoo")) })
        assertNotEquals(arguments, KgpJvmCompilerArgumentsBuilder())
        assertNotEquals(arguments, KgpJvmCompilerArgumentsBuilder().apply { applyCommandLineArguments(listOf("-Xbar")) })

        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(arguments) } }.toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as KgpJvmCompilerArgumentsBuilder

        assertEquals(arguments, restored)
        assertEquals(listOf("-Xfoo"), restored.commandLineArguments)
    }

    @Test
    fun `resetting arguments from strings is not supported`() {
        val arguments = KgpJvmCompilerArgumentsBuilder()

        @Suppress("DEPRECATION")
        assertFailsWith<UnsupportedOperationException> { arguments.applyArgumentStrings(listOf("-verbose")) }
    }

    @Test
    fun `string array values are decoded as arrays`() {
        val value = BtaArgumentValue.encode(arrayOf("a", "b"))

        assertEquals(listOf("a", "b"), (value.decode() as Array<*>).toList())
    }
}

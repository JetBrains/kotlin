/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests.compilerRunner

import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.JsCompilerLinkingArguments
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.MetadataArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentLevel
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentLevel.*
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BtaArgumentLevelTest {

    @Test
    fun `every level resolves its keys`() {
        BtaArgumentLevel.entries.forEach { level ->
            assertTrue(level.argumentsKeysById.isNotEmpty(), "Level $level has no keys")
        }
    }

    @Test
    fun `key ids are equal to the declaring field names`() {
        BtaArgumentLevel.entries.forEach { level ->
            level.argumentsKeysById.forEach { (id, key) ->
                assertSame(level, BtaArgumentLevel.of(key), "Key $id is resolved to another level")
                assertEquals(id, level.idOfArgumentKey(key))
            }
        }
        val jvmFieldNames = JvmCompilerArguments::class.java.fields
            .filter { Modifier.isStatic(it.modifiers) && it.type == JvmCompilerArguments.JvmCompilerArgument::class.java }
            .map { it.name }
            .toSet()
        assertEquals(jvmFieldNames, JVM.argumentsKeysById.keys)
    }

    @Test
    fun `canonical key instances are resolved by id`() {
        assertSame(CommonToolArguments.VERBOSE, TOOL.argumentKeyById("VERBOSE"))
        assertSame(CommonCompilerArguments.OPT_IN, COMMON.argumentKeyById("OPT_IN"))
        assertSame(JvmCompilerArguments.CLASSPATH, JVM.argumentKeyById("CLASSPATH"))
        assertSame(MetadataArguments.MODULE_NAME, METADATA.argumentKeyById("MODULE_NAME"))
        assertSame(CommonJsAndWasmArguments.LIBRARIES, COMMON_JS_AND_WASM.argumentKeyById("LIBRARIES"))
        assertSame(JsCompilerLinkingArguments.MODULE_KIND, JS_LINKING.argumentKeyById("MODULE_KIND"))
    }

    @Test
    fun `canonical key is not resolved on another level`() {
        assertSame(JVM, BtaArgumentLevel.of(JvmCompilerArguments.MODULE_NAME))
        assertSame(METADATA, BtaArgumentLevel.of(MetadataArguments.MODULE_NAME))
        assertFailsWith<IllegalStateException> { TOOL.argumentKeyById("CLASSPATH") }
    }

    @Test
    fun `parents mirror the supertypes of BTA arguments interfaces`() {
        val levelsByOwner = BtaArgumentLevel.entries.associateBy { it.argumentsKeysById.values.first().ownerInterface() }
        levelsByOwner.forEach { (owner, level) ->
            assertEquals(owner.interfaces.map { levelsByOwner.getValue(it) }.toSet(), level.parents, "Parents of $level")
        }
    }

    @Test
    fun `hierarchy contains all extended levels`() {
        assertEquals(setOf(TOOL, COMMON, JVM), JVM.hierarchy)
        assertEquals(setOf(TOOL, COMMON, METADATA), METADATA.hierarchy)
        assertEquals(
            setOf(TOOL, COMMON, COMMON_KLIB_BASED, COMMON_KLIB_BASED_KLIB, COMMON_JS_AND_WASM, COMMON_JS_AND_WASM_KLIB, JS, JS_KLIB),
            JS_KLIB.hierarchy,
        )
        assertEquals(
            setOf(
                TOOL, COMMON, COMMON_KLIB_BASED, COMMON_KLIB_BASED_LINKING, COMMON_JS_AND_WASM, COMMON_JS_AND_WASM_LINKING,
                WASM, WASM_LINKING,
            ),
            WASM_LINKING.hierarchy,
        )
    }

    @Test
    fun `argument ids are unique within each hierarchy`() {
        BtaArgumentLevel.entries.forEach { leaf ->
            leaf.hierarchy.forEach { level ->
                level.argumentsKeysById.keys.forEach { id -> assertSame(level, leaf.levelByArgumentId(id), "$id in $leaf") }
            }
        }
        assertSame(JVM, JVM.levelByArgumentId("MODULE_NAME"))
        assertSame(METADATA, METADATA.levelByArgumentId("MODULE_NAME"))
        assertSame(TOOL, JVM.levelByArgumentId("VERBOSE"))
        assertFailsWith<IllegalStateException> { METADATA.levelByArgumentId("JVM_TARGET") }
    }

    /** The BTA arguments interface declaring the key, e.g. [JvmCompilerArguments] for [JvmCompilerArguments.JvmCompilerArgument]. */
    private fun Any.ownerInterface(): Class<*> = javaClass.enclosingClass
}

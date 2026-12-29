/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.reflect.typeOf

class FakeBtaArgument<V>(val id: String)

enum class FakeBtaMode(val stringValue: String) {
    FIRST("first"),
    SECOND("second"),
}

interface FakeBtaParentArguments {
    companion object {
        @JvmField
        val FLAG: FakeBtaArgument<Boolean> = FakeBtaArgument("FLAG")

        @JvmField
        val MODE: FakeBtaArgument<FakeBtaMode?> = FakeBtaArgument("MODE")

        @JvmField
        val NAMES: FakeBtaArgument<List<String>> = FakeBtaArgument("NAMES")

        @JvmField
        val NAME: FakeBtaArgument<String?> = FakeBtaArgument("NAME")

        @JvmField
        val DUPLICATED: FakeBtaArgument<String?> = FakeBtaArgument("DUPLICATED")
    }
}

interface FakeBtaChildArguments : FakeBtaParentArguments {
    companion object {
        @JvmField
        val DUPLICATED: FakeBtaArgument<String?> = FakeBtaArgument("DUPLICATED")
    }
}

class BtaArgumentsMappingTest {
    private val owners = listOf(FakeBtaChildArguments::class.java, FakeBtaParentArguments::class.java)

    private fun resolve(
        keyName: String,
        gradleType: kotlin.reflect.KType,
        gradleNullable: Boolean = false,
        gradleStringValues: List<String>? = null,
    ) = resolveBtaAssignment("Option 'option'", keyName, owners, gradleType, gradleNullable, gradleStringValues)

    private fun failureOf(action: () -> Unit): String? = assertThrows(IllegalStateException::class.java, action).message

    @Test
    fun testKeyNames() {
        assertEquals("WERROR", btaArgumentKeyName("Werror"))
        assertEquals("JVM_TARGET", btaArgumentKeyName("jvm-target"))
        assertEquals("X_ES_CLASSES", btaArgumentKeyName("Xes-classes"))
        assertEquals("XX_LANGUAGE", btaArgumentKeyName("XXlanguage"))
        assertEquals("X", btaArgumentKeyName("X"))
    }

    @Test
    fun testKeyIsFoundInParent() {
        val assignment = resolve("FLAG", typeOf<Boolean>())
        assertEquals(FakeBtaParentArguments::class.java.name, assignment.key.ownerType)
        assertEquals(BtaValueConversion.Direct, assignment.conversion)
    }

    @Test
    fun testMissingKeyFails() {
        assertEquals(
            "Option 'option' has no BTA key 'ABSENT' in FakeBtaChildArguments, FakeBtaParentArguments. " +
                    "Add the argument to the BTA arguments or exclude the Gradle option from the BTA sync.",
            failureOf { resolve("ABSENT", typeOf<Boolean>()) },
        )
    }

    @Test
    fun testAmbiguousKeyFails() {
        assertEquals(
            "Option 'option' has an ambiguous BTA key 'DUPLICATED': " +
                    "${FakeBtaChildArguments::class.java.name}, ${FakeBtaParentArguments::class.java.name}",
            failureOf { resolve("DUPLICATED", typeOf<String>()) },
        )
    }

    @Test
    fun testDirectConversions() {
        assertEquals(BtaValueConversion.Direct, resolve("NAMES", typeOf<List<String>>()).conversion)
        assertEquals(BtaValueConversion.Direct, resolve("NAME", typeOf<String>(), gradleNullable = true).conversion)
        assertEquals(BtaValueConversion.Direct, resolve("NAME", typeOf<String>(), gradleNullable = false).conversion)
    }

    @Test
    fun testNullableValueForNonNullableKeyFails() {
        assertEquals(
            "Option 'option' may be unset, but the value of BTA key ${FakeBtaParentArguments::class.java.name}.FLAG " +
                    "is not nullable (kotlin.Boolean).",
            failureOf { resolve("FLAG", typeOf<Boolean>(), gradleNullable = true) },
        )
    }

    @Test
    fun testTypeMismatchFails() {
        assertEquals(
            "Option 'option' of type kotlin.String cannot be converted to the type kotlin.Boolean " +
                    "of BTA key ${FakeBtaParentArguments::class.java.name}.FLAG.",
            failureOf { resolve("FLAG", typeOf<String>()) },
        )
        assertEquals(
            "Option 'option' of type kotlin.collections.List<kotlin.Int> cannot be converted to the type " +
                    "kotlin.collections.List<kotlin.String> of BTA key ${FakeBtaParentArguments::class.java.name}.NAMES.",
            failureOf { resolve("NAMES", typeOf<List<Int>>()) },
        )
    }

    @Test
    fun testEnumConversion() {
        val assignment = resolve("MODE", typeOf<String>(), gradleNullable = true, gradleStringValues = listOf("first", "second"))
        assertEquals(BtaValueConversion.ByStringValue(FakeBtaMode::class.java.name), assignment.conversion)
    }

    @Test
    fun testEnumValueMissingInBtaFails() {
        assertEquals(
            "Option 'option' has values [third], which are not available in ${FakeBtaMode::class.java.name} " +
                    "([first, second]) of BTA key ${FakeBtaParentArguments::class.java.name}.MODE.",
            failureOf { resolve("MODE", typeOf<String>(), gradleNullable = true, gradleStringValues = listOf("first", "third")) },
        )
    }

    @Test
    fun testStringValuesForNonEnumKeyFails() {
        assertEquals(
            "Option 'option' has a fixed set of string values, but the type kotlin.String? " +
                    "of BTA key ${FakeBtaParentArguments::class.java.name}.NAME is not an enum.",
            failureOf { resolve("NAME", typeOf<String>(), gradleNullable = true, gradleStringValues = listOf("first")) },
        )
    }

    @Test
    fun testGradleEnumStringValues() {
        assertEquals(JvmTarget.entries.map { it.target }, gradleEnumStringValues(JvmTarget::class.java, "target"))
    }

    @Test
    fun testBuilderLevelsReferenceExistingBtaClasses() {
        for (level in BtaBuilderLevel.entries) {
            assertEquals(level.keyOwners.size, level.keyOwners.toSet().size, "Duplicated key owners in $level")
        }
    }
}

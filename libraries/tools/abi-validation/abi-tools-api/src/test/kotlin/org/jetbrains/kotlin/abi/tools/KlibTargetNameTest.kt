/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.abi.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class KlibTargetNameTest {
    @Test
    fun customSdkNamesDoNotExposeAbiVersionsInDumps() {
        val concrete = "custom_sdk.phone.arm64.1"
        val target = KlibTarget("customSdk")
        assertEquals(target, KlibTarget.fromKonanTargetName("custom_sdk"))
        assertEquals(target, KlibTarget.fromKonanTargetName(concrete))
        assertEquals(target, KlibTarget.fromKonanTargetName("$concrete.local.${"b".repeat(64)}"))
        assertEquals("customSdk.phone", target.configureName("phone").toString())
        assertFailsWith<IllegalArgumentException> { KlibTarget.fromKonanTargetName("custom_sdk_other") }
    }

    @Test
    fun parse() {
        assertEquals("a.b", KlibTarget("a", "b").toString())
        assertEquals("a", KlibTarget("a").toString())
        assertEquals("a", KlibTarget("a", "a").toString())

        assertFailsWith<IllegalArgumentException> { KlibTarget.parse("") }
        assertFailsWith<IllegalArgumentException> { KlibTarget.parse(" ") }
        assertFailsWith<IllegalArgumentException> { KlibTarget.parse("a.b.c") }
        assertFailsWith<IllegalArgumentException> { KlibTarget.parse("a.") }
        assertFailsWith<IllegalArgumentException> { KlibTarget.parse(".a") }

        KlibTarget.parse("a.b").let {
            assertEquals("b", it.configurableName)
            assertEquals("a", it.targetName)
        }

        KlibTarget.parse("a.a").let {
            assertEquals("a", it.configurableName)
            assertEquals("a", it.targetName)
        }

        KlibTarget.parse("a").let {
            assertEquals("a", it.configurableName)
            assertEquals("a", it.targetName)
        }
    }

    @Test
    fun validate() {
        assertFailsWith<IllegalArgumentException> {
            KlibTarget("a.b", "c")
        }
        assertFailsWith<IllegalArgumentException> {
            KlibTarget("a", "b.c")
        }
    }

    @Test
    fun targetsEqual() {
        assertEquals(KlibTarget.parse("androidNativeArm64"), KlibTarget.parse("androidNativeArm64"))
        assertNotEquals(KlibTarget.parse("androidNativeArm64"), KlibTarget.parse("androidNativeArm32"))

        assertEquals(
            KlibTarget.parse("androidNativeArm64.android"), KlibTarget.parse("androidNativeArm64.android")
        )
        assertNotEquals(
            KlibTarget.parse("androidNativeArm64.android"), KlibTarget.parse("androidNativeArm64")
        )

        assertEquals(
            KlibTarget.parse("androidNativeArm64.androidNativeArm64"),
            KlibTarget.parse("androidNativeArm64")
        )
    }

    @Test
    fun targetHashCode() {
        assertEquals(
            KlibTarget.parse("androidNativeArm64").hashCode(),
            KlibTarget.parse("androidNativeArm64").hashCode()
        )
        assertNotEquals(
            KlibTarget.parse("androidNativeArm64").hashCode(),
            KlibTarget.parse("androidNativeArm32").hashCode()
        )

        assertEquals(
            KlibTarget.parse("androidNativeArm64.android").hashCode(),
            KlibTarget.parse("androidNativeArm64.android").hashCode()
        )
        assertNotEquals(
            KlibTarget.parse("androidNativeArm64.android").hashCode(),
            KlibTarget.parse("androidNativeArm64").hashCode()
        )

        assertEquals(
            KlibTarget.parse("androidNativeArm64.androidNativeArm64").hashCode(),
            KlibTarget.parse("androidNativeArm64").hashCode()
        )
    }
}

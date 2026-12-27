/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.abi

import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetType
import org.jetbrains.kotlin.konan.target.KonanTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AbiValidationKonanTargetsTest {
    @Test
    fun customSdkNamesUseOneCanonicalTargetType() {
        val concrete = "custom_sdk.phone.arm64.${"a".repeat(64)}"
        val targetType = KlibTargetType.fromCanonicalName("customSdk")
        assertEquals(targetType, KlibTargetType.fromKonanTargetName("custom_sdk"))
        assertEquals(targetType, KlibTargetType.fromKonanTargetName(concrete))
        assertEquals(targetType, KlibTargetType.fromKonanTargetName("$concrete.local.${"b".repeat(64)}"))
        assertFailsWith<IllegalArgumentException> { KlibTargetType.fromKonanTargetName("custom_sdk_other") }
    }

    @Test
    fun testAllKonanTargetsAreMappedInKlibTargetType() {
        val unknowKonanTargets = KonanTarget.predefinedTargets.keys.mapNotNull {
            try {
                KlibTargetType.fromKonanTargetName(it)
                null
            } catch (_: Exception) {
                it
            }
        }
        assertEquals(emptyList(), unknowKonanTargets, "There are unrecognized in ABI Validation Konan targets: $unknowKonanTargets")
    }
}
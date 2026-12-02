/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.stubs

import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.stubs.impl.ModifierMaskUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Modifier list stubs store their modifiers and special flags as the bits of a mask. Stubs that the IDE has already saved keep
 * their masks, so if a bit starts to mean something else without a stub version bump, the IDE reads wrong modifiers and flags
 * from them (KTIJ-18193).
 */
class ModifierMaskLayoutTest {
    @Test
    @OptIn(KtImplementationDetail::class)
    fun testLayout() {
        val bitNames = (0 until Long.SIZE_BITS)
            .map { ModifierMaskUtils.maskToString(1L shl it).removeSurrounding("[", "]") }
            .dropLastWhile { it.isEmpty() }

        assertEquals(
            EXPECTED_BIT_NAMES,
            bitNames,
            "The bits of the modifier mask have changed: increase `BINARY_STUB_VERSION` in `KotlinStubVersions`, " +
                    "and `SOURCE_STUB_VERSION` too unless only special flags have changed (source stubs don't store them), " +
                    "then update `EXPECTED_BIT_NAMES`",
        )
    }
}

private val EXPECTED_BIT_NAMES = listOf(
    "public", "protected", "private", "internal",
    "expect", "actual",
    "final", "open", "abstract", "sealed",
    "const",
    "external",
    "override",
    "lateinit",
    "tailrec",
    "vararg",
    "suspend",
    "inner",
    "enum", "annotation", "fun",
    "companion",
    "inline",
    "value",
    "infix",
    "operator",
    "data",
    "error",
    "out", "in",
    "reified",
    "noinline",
    "crossinline",
    "MustUseReturnValue", "IgnorableReturnValue",
)

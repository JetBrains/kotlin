/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.arguments.dsl.types

import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.jetbrains.kotlin.konan.target.KonanTarget as CompilerKonanTarget

class KonanTargetConsistency {
    /**
     * The targets the compiler can't compile for anymore. It keeps them only to report a deprecation error.
     */
    private val removedCompilerTargets = setOf("watchos_arm32")

    @Test
    fun supportedTargetsAreConsistent() {
        // The portable KLIB target has no architecture. An SDK selects the concrete backend at link time.
        val predefined = CompilerKonanTarget.predefinedTargets.keys
        assertFalse(NativeCustomSdk.PORTABLE_TARGET in predefined)
        assertEquals(
            expected = (predefined - removedCompilerTargets + NativeCustomSdk.PORTABLE_TARGET).sorted(),
            actual = KonanTarget.entries.filter { it.releaseVersionsMetadata.removedVersion == null }.map { it.targetName }.sorted(),
            message = "Targets supported by the compiler differ from the non-removed entries of the 'KonanTarget' DSL type. " +
                    "Please add the missing targets or set 'removedVersion' for the removed ones.",
        )
    }

    @Test
    fun deprecatedTargetsAreConsistent() {
        assertEquals(
            expected = CompilerKonanTarget.deprecatedTargets.map { it.name }.sorted(),
            actual = KonanTarget.entries
                .filter { it.releaseVersionsMetadata.deprecatedVersion != null && it.targetName in CompilerKonanTarget.predefinedTargets }
                .map { it.targetName }
                .sorted(),
            message = "Targets deprecated in the compiler differ from the entries of the 'KonanTarget' DSL type with 'deprecatedVersion'.",
        )
    }
}

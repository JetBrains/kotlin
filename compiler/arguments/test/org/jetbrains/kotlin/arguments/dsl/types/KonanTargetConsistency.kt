/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.arguments.dsl.types

import org.jetbrains.kotlin.konan.target.generator.NativeTargetsParser
import org.junit.jupiter.api.Test
import kotlin.io.path.Path
import kotlin.test.assertEquals

/**
 * Checks the `KonanTarget` argument type against `native/targets/kotlin-native-targets.yaml`, the source of truth for
 * Kotlin/Native targets.
 */
class KonanTargetConsistency {
    private val nativeTargets = NativeTargetsParser.parse(
        Path(System.getProperty("kotlin.native.targets.file") ?: error("Run the test with Gradle: 'kotlin.native.targets.file' is not set"))
    )

    private val currentEntries = KonanTarget.entries.filter { it.releaseVersionsMetadata.removedVersion == null }

    @Test
    fun supportedTargetsAreConsistent() {
        assertEquals(
            expected = nativeTargets.targets.map { it.name }.sorted(),
            actual = currentEntries.map { it.targetName }.sorted(),
            message = "Targets of kotlin-native-targets.yaml differ from the non-removed entries of the 'KonanTarget' DSL type. " +
                    "Please add the missing targets or set 'removedVersion' for the removed ones.",
        )
    }

    @Test
    fun deprecatedTargetsAreConsistent() {
        val deprecatedInTargetsFile = nativeTargets.targets.filter { it.deprecation != null }.map { it.name }.toSet()
        val deprecatedInArguments = currentEntries.filter { it.releaseVersionsMetadata.deprecatedVersion != null }.map { it.targetName }.toSet()

        assertEquals(
            expected = (deprecatedInTargetsFile - knownDeprecationMismatches).sorted(),
            actual = (deprecatedInArguments - knownDeprecationMismatches).sorted(),
            message = "Targets deprecated in kotlin-native-targets.yaml differ from the entries of the 'KonanTarget' DSL type " +
                    "with 'deprecatedVersion'. Please set 'deprecatedVersion' to the release that deprecated the target.",
        )
        assertEquals(
            expected = knownDeprecationMismatches.sorted(),
            actual = (deprecatedInTargetsFile - deprecatedInArguments).filter { it in knownDeprecationMismatches }.sorted(),
            message = "A known mismatch is fixed. Remove it from 'knownDeprecationMismatches'.",
        )
    }

    private companion object {
        /**
         * Targets that Kotlin/Native deprecated without a `deprecatedVersion` in the `KonanTarget` DSL type.
         *
         * The Android targets were deprecated in KT-87873, and `watchos_arm32` came back as a target that fails with a deprecation
         * error in KT-87513. Setting `deprecatedVersion` for them changes the generated Build Tools API, so it is left to the owners
         * of the type.
         */
        val knownDeprecationMismatches = setOf("android_x64", "android_x86", "android_arm32", "android_arm64", "watchos_arm32")
    }
}

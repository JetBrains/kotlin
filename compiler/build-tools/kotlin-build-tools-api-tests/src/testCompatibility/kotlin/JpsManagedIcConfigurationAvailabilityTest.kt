/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(InternalBuildToolsApi::class)

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.jps.InternalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.jps.jvm.JvmJpsManagedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.CompilerIncrementalCache
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.CompilerIncrementalCompilationComponents
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.CompilerTargetId
import org.jetbrains.kotlin.buildtools.api.jps.jvm.operations.jpsManagedIcConfigurationBuilder
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain.Companion.jvm
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaVersionsOnlyCompilationTest
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.Path

// KT-92020
@DisplayName("The availability of the JPS-managed incremental compilation configuration")
class JpsManagedIcConfigurationAvailabilityTest : BaseCompilationTest() {

    @DisplayName("The configuration builder is available from Kotlin compiler version 2.5.0 and names that version before it")
    @BtaVersionsOnlyCompilationTest
    fun testJpsManagedIcConfigurationAvailability(kotlinToolchains: KotlinToolchains) {
        val builder = kotlinToolchains.jvm.jvmCompilationOperationBuilder(emptyList(), Path("."))
        val components = object : CompilerIncrementalCompilationComponents {
            override fun getIncrementalCache(target: CompilerTargetId): CompilerIncrementalCache = error("not reached")
        }
        if (KotlinToolingVersion(kotlinToolchains.getCompilerVersion()) < KotlinToolingVersion(2, 5, 0, "snapshot")) {
            val exception = assertThrows<IllegalStateException> { builder.jpsManagedIcConfigurationBuilder(components) }
            assertTrue("2.5.0" in exception.message.orEmpty()) {
                "The message should name compiler version 2.5.0, was: ${exception.message}"
            }
        } else {
            assertInstanceOf<JvmJpsManagedIncrementalCompilationConfiguration.Builder>(
                builder.jpsManagedIcConfigurationBuilder(components)
            )
        }
    }
}

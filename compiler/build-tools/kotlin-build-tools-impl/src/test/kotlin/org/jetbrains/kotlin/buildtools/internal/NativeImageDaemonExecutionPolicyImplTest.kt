/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

@OptIn(UseFromImplModuleRestricted::class)
class NativeImageDaemonExecutionPolicyImplTest {

    @Test
    @DisplayName("Modifying a deep copy of the native image daemon policy does not affect the original policy")
    fun testDeepCopyIndependence() {
        val policy = NativeImageDaemonExecutionPolicyImpl(Path("dist")).apply {
            maxHeapSize = "1g"
            shutdownDelayMillis = 42
            daemonRunDirPath = Path("run")
            logsPath = Path("logs")
        }
        val copy = policy.deepCopy()

        copy.maxHeapSize = "2g"
        copy.shutdownDelayMillis = null
        copy.daemonRunDirPath = Path("another-run")
        copy.logsPath = Path("another-logs")

        assertEquals("1g", policy.maxHeapSize)
        assertEquals(42L, policy.shutdownDelayMillis)
        assertEquals(Path("run"), policy.daemonRunDirPath)
        assertEquals(Path("logs"), policy.logsPath)
    }

    @Test
    @DisplayName("MAX_HEAP_SIZE rejects values higher than 32GB")
    fun testMaxHeapSizeUpToLimit() {
        val policy = NativeImageDaemonExecutionPolicyImpl(Path("dist"))

        listOf("32g", "32768m", "33554432k", "34359738368").forEach { heapSize ->
            policy[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE] = heapSize
            assertEquals(heapSize, policy[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE])
        }

        listOf("33g", "32769m", "33554433k", "34359738369").forEach { heapSize ->
            val exception = assertThrows<IllegalArgumentException> {
                policy[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE] = heapSize
            }
            assertEquals(
                "Invalid value for MAX_HEAP_SIZE: '$heapSize'. Native images can't have max heap size greater than 32GB.",
                exception.message,
            )
        }
    }
}

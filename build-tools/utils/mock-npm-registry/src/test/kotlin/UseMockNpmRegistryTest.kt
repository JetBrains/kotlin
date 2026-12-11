/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

@UseMockNpmRegistry
class UseMockNpmRegistryTest {

    @Test
    fun registryIsStarted(registry: MockNpmRegistry) {
        assertEquals(404, status(registry.url + "unknown"))
    }

    @Test
    fun parametersOfOneTestGetTheSameRegistry(first: MockNpmRegistry, second: MockNpmRegistry) {
        assertSame(first, second)
    }

    /** Checks that the registry is stopped after the test, which is only observable after the test ends. */
    @Nested
    inner class RegistryIsStoppedAfterTheTest {
        @Test
        fun rememberRegistryUrl(registry: MockNpmRegistry) {
            registryUrl = registry.url
        }
    }

    private companion object {
        var registryUrl: String? = null

        @JvmStatic
        @AfterAll
        fun registryOfFinishedTestIsStopped() {
            val url = checkNotNull(registryUrl) { "The nested test did not run" }
            assertFailsWith<ConnectException> { status(url) }
        }

        fun status(url: String): Int {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                return connection.responseCode
            } finally {
                connection.disconnect()
            }
        }
    }
}

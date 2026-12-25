/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.native.interop.gen

import kotlinx.cinterop.JvmCInteropCallbacks
import kotlinx.cinterop.callbacksLibName
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class LoadKonanLibraryTest {
    /**
     * If a library is loaded twice, JNI can bind the functions that use the same native state to different copies of it.
     */
    @Test
    fun `parallel calls load the library once`() {
        val tempDir = Files.createTempDirectory("loadKonanLibraryTest").toFile().apply { deleteOnExit() }
        val properties = mapOf(
                // Load a temporary copy of the library, so that the number of copies is the number of loads.
                "kotlin.native.tool.runFromDaemon" to "true",
                "kotlin.native.tool.safeLoadKonanLibrary" to "true",
                "java.io.tmpdir" to tempDir.absolutePath,
        )
        withSystemProperties(properties) {
            // Other tests also load this library. Don't let them affect this test, or get their functions bound to its copies.
            val classpath = listOf(JvmCInteropCallbacks::class, Unit::class).map { it.java.protectionDomain.codeSource.location }
            URLClassLoader(classpath.toTypedArray(), null).use { classLoader ->
                val loadKonanLibrary = Class.forName("kotlinx.cinterop.JvmUtilsKt", true, classLoader)
                        .getMethod("loadKonanLibrary", String::class.java, String::class.java)
                runInParallel(threadCount = 8) { loadKonanLibrary.invoke(null, callbacksLibName, null) }
            }
        }
        val libraryFileName = System.mapLibraryName(callbacksLibName)
        assertEquals(1, tempDir.walk().count { it.name == libraryFileName }, "Unexpected number of loaded copies")
    }

    private fun runInParallel(threadCount: Int, block: () -> Unit) {
        val executor = Executors.newFixedThreadPool(threadCount)
        try {
            val barrier = CyclicBarrier(threadCount)
            val task = Callable {
                barrier.await()
                block()
            }
            List(threadCount) { executor.submit(task) }.forEach { it.get(1, TimeUnit.MINUTES) }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun withSystemProperties(properties: Map<String, String>, block: () -> Unit) {
        val oldValues = properties.keys.associateWith { System.getProperty(it) }
        try {
            properties.forEach { (key, value) -> System.setProperty(key, value) }
            block()
        } finally {
            oldValues.forEach { (key, value) ->
                if (value == null) System.clearProperty(key) else System.setProperty(key, value)
            }
        }
    }
}

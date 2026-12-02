/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir

import com.intellij.openapi.util.SystemInfo
import org.jetbrains.kotlin.utils.FileUtilKt
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.Isolated
import java.io.File
import java.lang.management.ManagementFactory
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import kotlin.test.assertEquals

@Isolated
@Execution(ExecutionMode.SAME_THREAD)
class FirMetaModularizedTest {

    private fun List<String>.filterArguments() = filterNot { it.startsWith("-Djava.security.manager") }

    @Test
    fun doTest() {
        val runtimeBean = ManagementFactory.getRuntimeMXBean()
        val javaExePath = when {
            SystemInfo.isWindows -> "\\bin\\java.exe"
            else -> "/bin/java"
        }
        val jvmCommand = System.getProperty("java.home") + javaExePath

        val runCount = System.getProperty("fir.bench.multirun.count")?.toInt() ?: run {
            Assumptions.abort("Skipping modularized test: assuming it is not configured properly")
        }

        val startTimestamp = System.currentTimeMillis()
        val file = FileUtilKt.createTempFile("classpath_container", ".jar")
        file.deleteOnExit()
        val manifest = Manifest()
        manifest.mainAttributes.putValue(Attributes.Name.MANIFEST_VERSION.toString(), "1.0")
        manifest.mainAttributes.putValue(Attributes.Name.MAIN_CLASS.toString(), StandaloneResolveModularizedTestCliRunner::class.java.canonicalName)
        manifest.mainAttributes.putValue(
            Attributes.Name.CLASS_PATH.toString(),
            runtimeBean.classPath.split(File.pathSeparator).joinToString(" ") {
                val f = File(it)
                f.toURI().toString()
            }
        )


        JarOutputStream(file.outputStream(), manifest).close()


        for (i in 0 until runCount) {
            val pb = ProcessBuilder()
                .inheritIO()
                .command(
                    jvmCommand,
                    *runtimeBean.inputArguments.filterArguments().toTypedArray(),
                    "-Dfir.bench.report.timestamp=$startTimestamp",
                    "-jar", file.toString()
                )
                .directory(File("").absoluteFile)

            val process = pb.start()

            assertEquals(0, process.waitFor(), "Forked test should complete normally")
        }
    }
}

/*
 * Copyright 2010-2015 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.compiler.embeddable

import org.jetbrains.kotlin.com.intellij.util.CompressionUtil
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.*
import java.net.URL
import java.net.URLClassLoader

private const val COMPILER_CLASS_FQN = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler"
private const val RELOCATED_LZ4_PACKAGE_PREFIX = "org.jetbrains.kotlin.net.jpountz."

class CompilerEmbeddableSmokeTests {

    @field:TempDir
    lateinit var tmpDir: File

    private val javaExecutable = File(File(System.getProperty("java.home"), "bin"), "java")

    private val compilerClasspath: List<File> by lazy {
        filesFromProp("compilerClasspath", "kotlin-compiler-embeddable.jar")
    }

    private val compilerClasspathUrls: Array<URL>
        get() = compilerClasspath.map { it.toURI().toURL() }.toTypedArray()

    private val compilationClasspath: List<File> by lazy {
        filesFromProp("compilationClasspath", "kotlin-stdlib.jar", "kotlin-script-runtime.jar")
    }

    private fun filesFromProp(propName: String, vararg defaultPaths: String): List<File> =
        (System.getProperty(propName)?.split(File.pathSeparator) ?: defaultPaths.asList()).map {
            File(it).takeIf(File::exists)
                ?: throw FileNotFoundException("cannot find ($it)")
        }

    @Test
    fun testSmoke() {
        val [out, code] = runCompiler(File("testData/projects/smoke/Smoke.kt").absolutePath)
        assertEquals(0, code, "compilation failed:\n" + out)
    }

    /**
     * Checks that the lz4 compression used by incremental compilation works in the embeddable jar.
     *
     * IC compresses its caches with lz4 through IntelliJ's `CompressionUtil`. If lz4 is missing from the jar, or its API
     * doesn't match the one IntelliJ was compiled against, IC throws `NoClassDefFoundError` or `NoSuchMethodError` when it
     * compresses a cache. The compiler then falls back to a full rebuild with only a warning,
     * or the build fails on Gradle 9.6+ (KT-87824).
     */
    @Test
    fun testLz4CompressionRoundTrip() {
        val fooClasses = List(100) { "class Foo$it { fun bar() = $it }" }
        val originalBytes = fooClasses.joinToString("\n").toByteArray()

        // The methods IC uses, through `PersistentHashMapValueStorage` and `CompressedAppendableFile`
        val compressedOutput = ByteArrayOutputStream()
        DataOutputStream(compressedOutput).use {
            CompressionUtil.writeCompressedWithoutOriginalBufferLength(it, originalBytes, originalBytes.size)
        }
        val compressedBytes = compressedOutput.toByteArray()
        val restoredBytes = DataInputStream(ByteArrayInputStream(compressedBytes)).use {
            CompressionUtil.readCompressedWithoutOriginalBufferLength(it, originalBytes.size)
        }

        assertTrue(
            compressedBytes.size < originalBytes.size,
            "expected lz4 to compress ${originalBytes.size} bytes, got ${compressedBytes.size}"
        )
        assertArrayEquals(originalBytes, restoredBytes)
    }

    /**
     * Checks that [testLz4CompressionRoundTrip] would catch lz4 missing from the embeddable jar,
     * by hiding the relocated lz4 classes and expecting compression to fail.
     */
    @Test
    // TODO maybe this could more easily tested by launching a thread with a custom classloader?
    fun testLz4CompressionFailsWithoutLz4() {
        val fooClasses = List(100) { "class Foo$it { fun bar() = $it }" }
        val originalBytes = fooClasses.joinToString("\n").toByteArray()

        HidingClassLoader(compilerClasspathUrls, hiddenPrefix = RELOCATED_LZ4_PACKAGE_PREFIX).use { classLoader ->
            val error = assertThrows<Throwable> {
                EmbeddedCompressionUtil(classLoader).compress(originalBytes)
            }

            val noClassDefFoundError = generateSequence(error) { it.cause }.filterIsInstance<NoClassDefFoundError>().firstOrNull()
            assertNotNull(noClassDefFoundError, "expected a NoClassDefFoundError, got: $error")
            assertTrue(
                noClassDefFoundError!!.message.orEmpty().replace('/', '.').startsWith(RELOCATED_LZ4_PACKAGE_PREFIX),
                "expected a missing lz4 class, got: $noClassDefFoundError"
            )
        }
    }

    private fun createProcess(cmd: List<String>, projectDir: File): Process {
        val builder = ProcessBuilder(cmd)
        builder.directory(projectDir)
        builder.redirectErrorStream(true)
        return builder.start()
    }

    private fun runCompiler(vararg arguments: String): Pair<String, Int> {
        val cmd = listOf(
            javaExecutable.absolutePath,
            "-Djava.awt.headless=true",
            "-cp",
            compilerClasspath.joinToString(File.pathSeparator),
            COMPILER_CLASS_FQN,
            "-cp",
            compilationClasspath.joinToString(File.pathSeparator)
        ) + arguments
        val proc = createProcess(cmd, tmpDir)
        return readOutput(proc)
    }

    private fun readOutput(process: Process): Pair<String, Int> {
        fun InputStream.readFully(): String {
            val text = reader().readText()
            close()
            return text
        }

        val stdout = process.inputStream!!.readFully()
        System.out.println(stdout)
        val stderr = process.errorStream!!.readFully()
        System.err.println(stderr)

        val result = process.waitFor()
        return stdout to result
    }
}

/**
 * Calls `CompressionUtil` as loaded by [classLoader], through the method IC uses to compress its caches.
 */
private class EmbeddedCompressionUtil(classLoader: ClassLoader) {
    private val compressionUtil = Class.forName(CompressionUtil::class.java.name, true, classLoader)
    private val write = compressionUtil.getMethod(
        "writeCompressedWithoutOriginalBufferLength", DataOutput::class.java, ByteArray::class.java, Int::class.javaPrimitiveType,
    )

    fun compress(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { write.invoke(null, it, bytes, bytes.size) }
        return output.toByteArray()
    }
}

/**
 * Loads classes from [urls], except those whose names start with [hiddenPrefix], as if they were missing.
 *
 * Its parent is the bootstrap class loader, because the test class loader has the embeddable jar, lz4 included.
 */
private class HidingClassLoader(urls: Array<URL>, private val hiddenPrefix: String) : URLClassLoader(urls, null) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        if (name.startsWith(hiddenPrefix)) throw ClassNotFoundException(name)
        return super.loadClass(name, resolve)
    }
}

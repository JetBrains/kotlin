/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.kapt.incremental

import org.gradle.api.artifacts.transform.TransformOutputs
import org.jetbrains.kotlin.gradle.testing.WithTemporaryFolder
import org.jetbrains.kotlin.gradle.testing.newTempDirectory
import org.jetbrains.kotlin.gradle.testing.newTempFile
import org.jetbrains.org.objectweb.asm.ClassWriter
import org.jetbrains.org.objectweb.asm.Opcodes
import org.junit.jupiter.api.io.TempDir
import java.io.BufferedOutputStream
import java.io.File
import java.io.InvalidClassException
import java.io.ObjectOutputStream
import java.nio.file.Path
import java.util.Hashtable
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ClasspathAnalyzerTest : WithTemporaryFolder {
    @field:TempDir
    override lateinit var temporaryFolder: Path


    @Test
    fun testDirectory() {
        val classesDir = newTempDirectory().toFile().also { dir ->
            dir.resolve("test").mkdirs()
            dir.resolve("test/A.class").writeBytes(emptyClass("test/A"))
            dir.resolve("test/B.class").writeBytes(emptyClass("test/B"))
            dir.resolve("ignore.txt").writeText("")
            dir.resolve("module-info.class").writeText("")
            dir.resolve("META-INF/versions/9/A.class").also {
                it.parentFile.mkdirs()
                it.writeBytes(emptyClass("A"))
            }
        }
        val outputs = TransformOutputsMock(newTempDirectory().toFile())
        transform(classesDir, outputs)

        val data = ClasspathEntryData.ClasspathEntrySerializer.loadFrom(outputs.createdOutputs.single())
        assertEquals(setOf("test/A", "test/B"), data.classAbiHash.keys)
        assertEquals(setOf("test/A", "test/B"), data.classDependencies.keys)
        assertEquals(emptySet<String>(), data.classDependencies["test/A"]!!.abiTypes)
        assertEquals(emptySet<String>(), data.classDependencies["test/A"]!!.privateTypes)

        assertEquals(emptySet<String>(), data.classDependencies["test/B"]!!.abiTypes)
        assertEquals(emptySet<String>(), data.classDependencies["test/B"]!!.privateTypes)
    }

    @Test
    fun testJar() {
        val inputJar = newTempFile("input.jar").toFile().also { jar ->
            ZipOutputStream(jar.outputStream()).use {
                it.putNextEntry(ZipEntry("test/A.class"))
                it.write(emptyClass("test/A"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("test/B.class"))
                it.write(emptyClass("test/B"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("ignored.txt"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("module-info.class"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("META-INF/versions/9/test/A.class"))
                it.write(emptyClass("test/A"))
                it.closeEntry()
            }
        }
        val outputs = TransformOutputsMock(newTempDirectory().toFile())
        transform(inputJar, outputs)

        val data = ClasspathEntryData.ClasspathEntrySerializer.loadFrom(outputs.createdOutputs.single())
        assertEquals(setOf("test/A", "test/B"), data.classAbiHash.keys)
        assertEquals(setOf("test/A", "test/B"), data.classDependencies.keys)
        assertEquals(emptySet<String>(), data.classDependencies["test/A"]!!.abiTypes)
        assertEquals(emptySet<String>(), data.classDependencies["test/A"]!!.privateTypes)

        assertEquals(emptySet<String>(), data.classDependencies["test/B"]!!.abiTypes)
        assertEquals(emptySet<String>(), data.classDependencies["test/B"]!!.privateTypes)
    }

    @Test
    fun testJarWithEntriesShuffled() {
        val jarA = newTempFile("inputA.jar").toFile().also { jar ->
            ZipOutputStream(jar.outputStream()).use {
                it.putNextEntry(ZipEntry("test/A.class"))
                it.write(emptyClass("test/A"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("test/B.class"))
                it.write(emptyClass("test/B"))
                it.closeEntry()
            }
        }
        val outputsA = TransformOutputsMock(newTempDirectory().toFile())
        transform(jarA, outputsA)

        val jarB = newTempFile("inputB.jar").toFile().also { jar ->
            ZipOutputStream(jar.outputStream()).use {
                it.putNextEntry(ZipEntry("test/B.class"))
                it.write(emptyClass("test/B"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("test/A.class"))
                it.write(emptyClass("test/A"))
                it.closeEntry()
            }
        }
        val outputsB = TransformOutputsMock(newTempDirectory().toFile())
        transform(jarB, outputsB)

        assertContentEquals(outputsA.createdOutputs.single().readBytes(), outputsB.createdOutputs.single().readBytes())
    }

    @Test
    fun emptyInput() {
        val outputs = TransformOutputsMock(newTempDirectory().toFile())
        transform(newTempDirectory("input").toFile(), outputs)

        val data = ClasspathEntryData.ClasspathEntrySerializer.loadFrom(outputs.createdOutputs.single())
        assertTrue(data.classAbiHash.isEmpty())
        assertTrue(data.classDependencies.isEmpty())
    }

    @Test
    fun snapshotBytesKeepDependencyOrderDeterministic() {
        val hash = ByteArray(2_048) { it.toByte() }
        val forward = newTempFile("forward.bin").toFile()
        val reverse = newTempFile("reverse.bin").toFile()
        val classNames = listOf("test/A", "test/B")
        val dependencyNames = listOf("external/A", "test/A")

        fun save(file: File, classes: List<String>, dependencies: List<String>) {
            val data = ClasspathEntryData()
            for (name in classes) {
                data.classAbiHash[name] = hash
                data.classDependencies[name] = ClassDependencies(dependencies, dependencies)
            }
            data.saveTo(file)
        }

        save(forward, classNames, dependencyNames)
        save(reverse, classNames.reversed(), dependencyNames.reversed())
        assertContentEquals(forward.readBytes(), reverse.readBytes())

        val restored = ClasspathEntryData.ClasspathEntrySerializer.loadFrom(forward)
        assertEquals(classNames.toSet(), restored.classAbiHash.keys)
        for (name in classNames) {
            assertContentEquals(hash, restored.classAbiHash.getValue(name))
            val dependencies = restored.classDependencies.getValue(name)
            assertEquals(dependencyNames.toSet(), dependencies.abiTypes.toSet())
            assertEquals(dependencyNames.toSet(), dependencies.privateTypes.toSet())
        }
    }

    @Test
    fun testJarsWithDependenciesWithinClasses() {
        val inputJar = newTempFile("input.jar").toFile().also { jar ->
            ZipOutputStream(jar.outputStream()).use {
                it.putNextEntry(ZipEntry("test/A.class"))
                it.write(emptyClass("test/A", "test/B"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("test/B.class"))
                it.write(emptyClass("test/B"))
                it.closeEntry()

                it.putNextEntry(ZipEntry("test/C.class"))
                it.write(emptyClass("test/C"))
                it.closeEntry()
            }
        }
        val outputs = TransformOutputsMock(newTempDirectory().toFile())
        transform(inputJar, outputs)

        val data = ClasspathEntryData.ClasspathEntrySerializer.loadFrom(outputs.createdOutputs.single())
        assertEquals(setOf("test/A", "test/B", "test/C"), data.classAbiHash.keys)
        assertEquals(setOf("test/A", "test/B", "test/C"), data.classDependencies.keys)
    }

    @Test
    fun testTamperedStructureFileIsRejected() {
        // A structure file referencing a class outside the whitelist stands in for a deserialization-gadget payload;
        // loadFrom must reject it instead of deserializing it (KT-88432).
        val tampered = newTempFile("output.bin").toFile()
        ObjectOutputStream(BufferedOutputStream(tampered.outputStream())).use {
            it.writeObject(Hashtable<String, String>().apply { put("payload", "value") })
        }

        assertFailsWith<InvalidClassException> {
            ClasspathEntryData.ClasspathEntrySerializer.loadFrom(tampered)
        }
    }

    private fun emptyClass(internalName: String, superClass: String = "java/lang/Object"): ByteArray {
        val writer = ClassWriter(Opcodes.API_VERSION)
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, superClass, emptyArray())
        return writer.toByteArray()
    }
}

class TransformOutputsMock(val outputDir: File) : TransformOutputs {
    val createdOutputs = mutableListOf<File>()

    override fun file(name: Any): File {
        val newFile = outputDir.resolve(name as String)
        createdOutputs.add(newFile)
        return newFile
    }

    override fun dir(name: Any): File {
        val newDir = outputDir.resolve(name as String)
        createdOutputs.add(newDir)
        return newDir
    }

}

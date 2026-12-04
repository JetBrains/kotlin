/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.kapt.incremental

import org.gradle.api.artifacts.transform.*
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Classpath
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.ClassWriter
import java.io.*
import java.security.MessageDigest
import java.util.zip.ZipFile

const val CLASS_STRUCTURE_ARTIFACT_TYPE = "class-structure"
private const val MODULE_INFO = "module-info.class"

@CacheableTransform
abstract class StructureTransformAction : TransformAction<TransformParameters.None> {

    @get:InputArtifact
    @get:Classpath
    @get:NormalizeLineEndings
    abstract val inputArtifact: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        try {
            transform(inputArtifact.get().asFile, outputs)
        } catch (e: Throwable) {
            throw e
        }
    }
}

/**
 * [StructureTransformLegacyAction] is a legacy version of [StructureTransformAction] and should only be used when gradle version is 5.3
 * or less. The reason of having this legacy artifact transform is that declaring inputArtifact as type Provider<FileSystemLocation> is not
 * supported until gradle version 5.4. Once our minimal supported gradle version is 5.4 or above, this legacy artifact transform can be
 * removed.
 */
@CacheableTransform
abstract class StructureTransformLegacyAction : TransformAction<TransformParameters.None> {

    @get:InputArtifact
    @get:Classpath
    @get:NormalizeLineEndings
    abstract val inputArtifact: File

    override fun transform(outputs: TransformOutputs) {
        try {
            transform(inputArtifact, outputs)
        } catch (e: Throwable) {
            throw e
        }
    }
}

internal fun transform(input: File, outputs: TransformOutputs) {
    val data = if (input.isDirectory) {
        visitDirectory(input)
    } else {
        visitJar(input)
    }

    val dataFile = outputs.file("output.bin")
    data.saveTo(dataFile)
}

private fun visitDirectory(directory: File): ClasspathEntryData {
    val entryData = ClasspathEntryData()

    directory.walk().filter {
        it.extension == "class"
                && !it.relativeTo(directory).toString().toLowerCaseAsciiOnly().startsWith("meta-inf")
                && it.name != MODULE_INFO
    }.forEach {
        val internalName = it.relativeTo(directory).invariantSeparatorsPath.dropLast(".class".length)
        BufferedInputStream(it.inputStream()).use { inputStream ->
            analyzeInputStream(inputStream, internalName, entryData)
        }
    }

    return entryData
}

private fun visitJar(jar: File): ClasspathEntryData {
    val entryData = ClasspathEntryData()

    ZipFile(jar).use { zipFile ->
        val entries = zipFile.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()

            if (entry.name.endsWith("class")
                && !entry.name.toLowerCaseAsciiOnly().startsWith("meta-inf")
                && entry.name != MODULE_INFO
            ) {
                BufferedInputStream(zipFile.getInputStream(entry)).use { inputStream ->
                    analyzeInputStream(inputStream, entry.name.dropLast(".class".length), entryData)
                }
            }
        }
    }

    return entryData
}

private fun analyzeInputStream(input: InputStream, internalName: String, entryData: ClasspathEntryData) {
    val abiExtractor = ClassAbiExtractor(ClassWriter(0))
    val typeDependenciesExtractor = ClassTypeExtractorVisitor(abiExtractor)
    ClassReader(input.readBytes()).accept(
        typeDependenciesExtractor,
        ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES
    )

    val bytes = abiExtractor.getBytes()
    val digest = MessageDigest.getInstance("MD5").digest(bytes)

    entryData.classAbiHash[internalName] = digest
    entryData.classDependencies[internalName] =
        ClassDependencies(typeDependenciesExtractor.getAbiTypes(), typeDependenciesExtractor.getPrivateTypes())
}

class ClasspathEntryData : Serializable {

    object ClasspathEntrySerializer {
        // `output.bin` only ever holds a single `ClasspathEntryData` whose custom `readObject` reads primitives. Restrict
        // deserialization to that class to prevent gadget-chain attacks via a tampered structure file (KT-88432).
        private val ALLOWED_CLASSES = setOf(ClasspathEntryData::class.java.name)

        fun loadFrom(file: File): ClasspathEntryData {
            FilteringObjectInputStream(BufferedInputStream(file.inputStream()), ALLOWED_CLASSES).use {
                return it.readObject() as ClasspathEntryData
            }
        }
    }

    @Transient
    var classAbiHash = mutableMapOf<String, ByteArray>()

    @Transient
    var classDependencies = mutableMapOf<String, ClassDependencies>()

    /**
     * Keeps snapshot bytes deterministic by visiting class names and their dependencies in sorted order.
     *
     * Only [classDependencies] is sorted: all of its keys are also keys of [classAbiHash],
     * so its order fixes the order of the ABI hash section as well.
     */
    private fun writeObject(output: ObjectOutputStream) {
        val names = LinkedHashMap<String, Int>()
        fun indexName(name: String): Int = names.getOrPut(name) { names.size }
        val emptyIds = IntArray(0)
        fun indexTypes(types: Collection<String>): IntArray {
            if (types.isEmpty()) return emptyIds
            val sortedTypes = types.sorted()
            return IntArray(sortedTypes.size) { indexName(sortedTypes[it]) }
        }

        val indexedDependencies = classDependencies.entries.sortedBy { it.key }.map { (name, dependencies) ->
            IndexedDependencies(
                indexName(name),
                classAbiHash[name]!!,
                indexTypes(dependencies.abiTypes),
                indexTypes(dependencies.privateTypes),
            )
        }

        output.writeInt(names.size)
        names.forEach { (key, value) ->
            output.writeInt(value)
            output.writeUTF(key)
        }

        output.writeInt(classAbiHash.size)
        indexedDependencies.forEach { entry ->
            output.writeInt(entry.classId)
            output.writeInt(entry.abiHash.size)
            output.write(entry.abiHash)
        }

        output.writeInt(indexedDependencies.size)
        indexedDependencies.forEach { entry ->
            output.writeInt(entry.classId)
            output.writeInt(entry.abiTypes.size)
            entry.abiTypes.forEach { output.writeInt(it) }
            output.writeInt(entry.privateTypes.size)
            entry.privateTypes.forEach { output.writeInt(it) }
        }
    }

    private class IndexedDependencies(
        val classId: Int,
        val abiHash: ByteArray,
        val abiTypes: IntArray,
        val privateTypes: IntArray,
    )

    /**
     * Uses an array for the name table because [writeObject] assigns consecutive IDs starting at zero.
     */
    @Suppress("UNCHECKED_CAST")
    private fun readObject(input: ObjectInputStream) {
        val namesSize = input.readInt()
        val names = arrayOfNulls<String>(namesSize)
        repeat(namesSize) {
            val classId = input.readInt()
            val classInternalName = input.readUTF()
            names[classId] = classInternalName
        }

        val abiHashesSize = input.readInt()
        classAbiHash = HashMap(abiHashesSize)
        repeat(abiHashesSize) {
            val internalName = names[input.readInt()]!!
            val byteArraySize = input.readInt()
            val hash = ByteArray(byteArraySize)
            input.readFully(hash)
            classAbiHash[internalName] = hash
        }

        val dependenciesSize = input.readInt()
        classDependencies = HashMap(dependenciesSize)

        repeat(dependenciesSize) {
            val internalName = names[input.readInt()]!!

            val abiTypesSize = input.readInt()
            val abiTypeNames = HashSet<String>(abiTypesSize)
            repeat(abiTypesSize) {
                abiTypeNames.add(names[input.readInt()]!!)
            }

            val privateTypesSize = input.readInt()
            val privateTypeNames = HashSet<String>(privateTypesSize)
            repeat(privateTypesSize) {
                privateTypeNames.add(names[input.readInt()]!!)
            }

            classDependencies[internalName] = ClassDependencies(abiTypeNames, privateTypeNames)
        }
    }

    fun saveTo(file: File) {
        ObjectOutputStream(BufferedOutputStream(file.outputStream())).use {
            it.writeObject(this)
        }
    }
}

class ClassDependencies(val abiTypes: Collection<String>, val privateTypes: Collection<String>)

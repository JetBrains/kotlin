/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.kapt.base.stubs.KotlinPosition
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * What the model of a module class needs that its classfile lacks: what the stub converter takes from the class's IR and FIR origins.
 * The stub task writes one file per class that has an `IrClass` origin ([ClsOriginWriter]), next to where its stub would be; the kapt
 * task reads it with the classfile. Offsets are the ranks of the origins' start offsets in the class's source file among the class's
 * members, [NO_OFFSET] for a member without a position or with one in another file: they only order members (`MembersPositionComparator`).
 */
internal class ClsClassOrigin(
    /** `IrClass.isInner`. */
    val isInner: Boolean,
    /** The `IrClass` parent: [PARENT_NOT_A_CLASS], [PARENT_CLASS] or [PARENT_INTERFACE]. */
    val parentKind: Int,
    /** Whether the stub converter strips `@kotlin.Metadata` (the `stripMetadata` option). */
    val stripMetadata: Boolean,
    /** Whether the stub converter corrects error types (the `correctErrorTypes` option). */
    val correctErrorTypes: Boolean,
    /** Whether the class has a position; without one, members are ordered by name and descriptor. */
    val hasPosition: Boolean,
    val kdoc: String?,
    /** Nested classes by internal name: their offsets in this class's source file. */
    val nestedOffsets: Map<String, Int>,
    /** Every field by name. */
    val fields: Map<String, ClsFieldOrigin>,
    /** The methods with an `IrFunction` origin, by name and descriptor; the converter writes no stub for the others. */
    val methods: Map<String, ClsMethodOrigin>,
    /**
     * With `correctErrorTypes`, the stub's imports, as written after `import `, e.g. `com.foo.Bar` or `com.foo.*`; a nested class has
     * its top-level class's. The corrected types name unresolved classes as written in the source, so they resolve against these.
     */
    val imports: List<String>,
    /** The stub's `extends` type if the converter corrected the supertypes ([interfaces] is not `null`); `null` if it has none. */
    val superclass: String?,
    /** The stub's interfaces if the converter corrected the supertypes, else `null`: the classfile's supertypes. */
    val interfaces: List<String>?,
    /**
     * With `correctErrorTypes`, the types the stub gives the class's `error.NonExistentClass` annotations, one per annotation in the
     * converter's order (the visible annotations, then the invisible ones): as written in the source, e.g. `GenAnno` or `gen.GenAnno`,
     * or `null` where the stub writes `java.lang.Object`. Empty without the option.
     */
    val annotationTypes: List<String?>,
    /**
     * The class literals that the stub has in the arguments of the class's annotations and the classfile lacks, as they are of unresolved
     * types: one entry per annotation (the visible annotations, then the invisible ones), `null` for one without such. An entry maps an
     * argument to all of its class literals in the stub, the resolved ones too, as written without `.class`, e.g.
     * `{"value": ["Imported", "gen.Qualified", "java.lang.String"]}`. An argument of an annotation in an argument is keyed by its path,
     * e.g. `inner.value` or, in an array, `inners.1.value`.
     */
    val annotationClassLiterals: List<Map<String, List<String>>?>,
    /**
     * The other arguments of the class's annotations that the stub has and the classfile lacks, as they refer to unresolved classes, e.g.
     * an enum entry: aligned and keyed like [annotationClassLiterals], each mapping an argument to the stub's text, e.g.
     * `{"e": "gen.GenEnum.A"}`.
     */
    val annotationErrorArguments: List<Map<String, String>?>,
) {
    fun write(file: File) {
        file.parentFile.mkdirs()
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(VERSION)
            out.writeBoolean(isInner)
            out.writeByte(parentKind)
            out.writeBoolean(stripMetadata)
            out.writeBoolean(correctErrorTypes)
            out.writeBoolean(hasPosition)
            out.writeText(kdoc)
            out.writeInt(nestedOffsets.size)
            for ([name, offset] in nestedOffsets) {
                out.writeText(name)
                out.writeInt(offset)
            }
            out.writeInt(fields.size)
            for ([name, field] in fields) {
                out.writeText(name)
                out.writeInt(field.offset)
                out.writeText(field.kdoc)
                out.writeConstant(field.stubConstant)
                out.writeText(field.type)
                out.writeTexts(field.annotationTypes)
                out.writeClassLiterals(field.annotationClassLiterals)
                out.writeErrorArguments(field.annotationErrorArguments)
            }
            out.writeInt(methods.size)
            for ([key, method] in methods) {
                out.writeText(key)
                out.writeBoolean(method.isOverride)
                out.writeInt(method.offset)
                out.writeText(method.kdoc)
                out.writeInt(method.parameterNames.size)
                method.parameterNames.forEach { out.writeText(it) }
                out.writeText(method.returnType)
                method.parameterTypes.forEach { out.writeText(it) }
                out.writeTexts(method.annotationTypes)
                method.parameterAnnotationTypes.forEach { out.writeTexts(it) }
                out.writeClassLiterals(method.annotationClassLiterals)
                method.parameterAnnotationClassLiterals.forEach { out.writeClassLiterals(it) }
                out.writeErrorArguments(method.annotationErrorArguments)
                method.parameterAnnotationErrorArguments.forEach { out.writeErrorArguments(it) }
            }
            out.writeInt(imports.size)
            imports.forEach { out.writeText(it) }
            out.writeText(superclass)
            out.writeInt(interfaces?.size ?: -1)
            interfaces?.forEach { out.writeText(it) }
            out.writeTexts(annotationTypes)
            out.writeClassLiterals(annotationClassLiterals)
            out.writeErrorArguments(annotationErrorArguments)
        }
    }

    companion object {
        private const val VERSION = 2

        const val NO_OFFSET = Int.MIN_VALUE

        const val PARENT_NOT_A_CLASS = 0
        const val PARENT_CLASS = 1
        const val PARENT_INTERFACE = 2

        fun read(file: File): ClsClassOrigin = DataInputStream(file.inputStream().buffered()).use { input ->
            val version = input.readInt()
            check(version == VERSION) { "Unsupported version $version of $file" }
            val isInner = input.readBoolean()
            val parentKind = input.readByte().toInt()
            val stripMetadata = input.readBoolean()
            val correctErrorTypes = input.readBoolean()
            val hasPosition = input.readBoolean()
            val kdoc = input.readText()
            val nested = LinkedHashMap<String, Int>()
            repeat(input.readInt()) { nested[input.readText()!!] = input.readInt() }
            val fields = LinkedHashMap<String, ClsFieldOrigin>()
            repeat(input.readInt()) {
                val name = input.readText()!!
                fields[name] = ClsFieldOrigin(
                    input.readInt(), input.readText(), input.readConstant(), input.readText(), input.readTexts(), input.readClassLiterals(),
                    input.readErrorArguments(),
                )
            }
            val methods = LinkedHashMap<String, ClsMethodOrigin>()
            repeat(input.readInt()) {
                val key = input.readText()!!
                val isOverride = input.readBoolean()
                val offset = input.readInt()
                val methodKdoc = input.readText()
                val names = List(input.readInt()) { input.readText()!! }
                val returnType = input.readText()
                val parameterTypes = List(names.size) { input.readText() }
                val annotationTypes = input.readTexts()
                val parameterAnnotationTypes = List(names.size) { input.readTexts() }
                val classLiterals = input.readClassLiterals()
                val parameterClassLiterals = List(names.size) { input.readClassLiterals() }
                val errorArguments = input.readErrorArguments()
                val parameterErrorArguments = List(names.size) { input.readErrorArguments() }
                methods[key] = ClsMethodOrigin(
                    isOverride, offset, methodKdoc, names, returnType, parameterTypes, annotationTypes, parameterAnnotationTypes,
                    classLiterals, parameterClassLiterals, errorArguments, parameterErrorArguments,
                )
            }
            val imports = List(input.readInt()) { input.readText()!! }
            val superclass = input.readText()
            val interfaceCount = input.readInt()
            val interfaces = if (interfaceCount < 0) null else List(interfaceCount) { input.readText()!! }
            ClsClassOrigin(
                isInner, parentKind, stripMetadata, correctErrorTypes, hasPosition, kdoc, nested, fields, methods, imports, superclass,
                interfaces, input.readTexts(), input.readClassLiterals(), input.readErrorArguments(),
            )
        }

        fun fileOf(dir: File, internalName: String): File = File(dir, "$internalName.kapt_origin")
    }
}

internal class ClsFieldOrigin(
    val offset: Int,
    val kdoc: String?,
    /** The constant javac sees for the field in its stub (`ClsFirInitializers.stubConstant`), if any. */
    val stubConstant: Any?,
    /** With `correctErrorTypes`, the stub's type of the field if the converter corrected it, else `null`: the classfile's. */
    val type: String?,
    /** Like [ClsClassOrigin.annotationTypes]. */
    val annotationTypes: List<String?>,
    /** Like [ClsClassOrigin.annotationClassLiterals]. */
    val annotationClassLiterals: List<Map<String, List<String>>?>,
    /** Like [ClsClassOrigin.annotationErrorArguments]. */
    val annotationErrorArguments: List<Map<String, String>?>,
)

internal class ClsMethodOrigin(
    /** The converter adds `@Override` (`isJvmOverride`). */
    val isOverride: Boolean,
    val offset: Int,
    val kdoc: String?,
    /** The names `getParametersInfo` gives the stub's parameters, before the model makes them valid Java names. */
    val parameterNames: List<String>,
    /**
     * With `correctErrorTypes`, if the converter corrected a type of the method, the stub's return type (`null` for a constructor) and
     * [parameterTypes]; else `null`: the classfile's.
     */
    val returnType: String?,
    /** Aligned with [parameterNames]; an entry is `null` where the classfile's type is shown. A vararg's type ends with `...`. */
    val parameterTypes: List<String?>,
    /** Like [ClsClassOrigin.annotationTypes]. */
    val annotationTypes: List<String?>,
    /** Like [ClsClassOrigin.annotationTypes], for each parameter; aligned with [parameterNames]. */
    val parameterAnnotationTypes: List<List<String?>>,
    /** Like [ClsClassOrigin.annotationClassLiterals]. */
    val annotationClassLiterals: List<Map<String, List<String>>?>,
    /** Like [ClsClassOrigin.annotationClassLiterals], for each parameter; aligned with [parameterNames]. */
    val parameterAnnotationClassLiterals: List<List<Map<String, List<String>>?>>,
    /** Like [ClsClassOrigin.annotationErrorArguments]. */
    val annotationErrorArguments: List<Map<String, String>?>,
    /** Like [ClsClassOrigin.annotationErrorArguments], for each parameter; aligned with [parameterNames]. */
    val parameterAnnotationErrorArguments: List<List<Map<String, String>?>>,
)

/**
 * The Kotlin positions of a class and its members, as `KaptLineMappingCollector` computes them: where KAPT3 reports javac's errors in
 * a stub. The stub task writes them next to the origin file; unlike it, they are no input of the processing, as they change with every
 * edit above the class.
 */
internal class ClsPositions(
    val classPosition: KotlinPosition?,
    /** By name. */
    val fields: Map<String, KotlinPosition>,
    /** By name and descriptor. */
    val methods: Map<String, KotlinPosition>,
) {
    fun write(file: File) {
        val paths = (listOfNotNull(classPosition) + fields.values + methods.values).map { it.path to it.isRelativePath }.distinct()
        val pathIndices = paths.withIndex().associate { it.value to it.index }
        fun DataOutputStream.writePosition(position: KotlinPosition) {
            writeInt(pathIndices.getValue(position.path to position.isRelativePath))
            writeInt(position.pos)
        }
        file.parentFile.mkdirs()
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(VERSION)
            out.writeInt(paths.size)
            for ([path, isRelativePath] in paths) {
                out.writeText(path)
                out.writeBoolean(isRelativePath)
            }
            out.writeBoolean(classPosition != null)
            classPosition?.let { out.writePosition(it) }
            for (byKey in listOf(fields, methods)) {
                out.writeInt(byKey.size)
                for ([key, position] in byKey) {
                    out.writeText(key)
                    out.writePosition(position)
                }
            }
        }
    }

    companion object {
        private const val VERSION = 1

        /** `null` if there is no file. */
        fun read(file: File): ClsPositions? {
            if (!file.isFile) return null
            return DataInputStream(file.inputStream().buffered()).use { input ->
                val version = input.readInt()
                check(version == VERSION) { "Unsupported version $version of $file" }
                val paths = List(input.readInt()) { input.readText()!! to input.readBoolean() }
                fun readPosition(): KotlinPosition = paths[input.readInt()].let { [path, isRelativePath] ->
                    KotlinPosition(path, isRelativePath, input.readInt())
                }
                val classPosition = if (input.readBoolean()) readPosition() else null
                val [fields, methods] = List(2) {
                    LinkedHashMap<String, KotlinPosition>().apply { repeat(input.readInt()) { put(input.readText()!!, readPosition()) } }
                }
                ClsPositions(classPosition, fields, methods)
            }
        }

        fun fileOf(dir: File, internalName: String): File = File(dir, "$internalName.kapt_positions")
    }
}

private fun DataOutputStream.writeText(text: String?) {
    if (text == null) {
        writeInt(-1)
    } else {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }
}

private fun DataOutputStream.writeTexts(texts: List<String?>) {
    writeInt(texts.size)
    texts.forEach { writeText(it) }
}

private fun DataInputStream.readTexts(): List<String?> = List(readInt()) { readText() }

private fun DataOutputStream.writeClassLiterals(literals: List<Map<String, List<String>>?>) {
    writeInt(literals.size)
    for (byArgument in literals) {
        writeInt(byArgument?.size ?: -1)
        byArgument?.forEach { [argument, types] ->
            writeText(argument)
            writeInt(types.size)
            types.forEach { writeText(it) }
        }
    }
}

private fun DataInputStream.readClassLiterals(): List<Map<String, List<String>>?> = List(readInt()) {
    val size = readInt()
    if (size < 0) null
    else LinkedHashMap<String, List<String>>().apply { repeat(size) { put(readText()!!, List(readInt()) { readText()!! }) } }
}

private fun DataOutputStream.writeErrorArguments(arguments: List<Map<String, String>?>) {
    writeInt(arguments.size)
    for (byArgument in arguments) {
        writeInt(byArgument?.size ?: -1)
        byArgument?.forEach { [argument, value] ->
            writeText(argument)
            writeText(value)
        }
    }
}

private fun DataInputStream.readErrorArguments(): List<Map<String, String>?> = List(readInt()) {
    val size = readInt()
    if (size < 0) null else LinkedHashMap<String, String>().apply { repeat(size) { put(readText()!!, readText()!!) } }
}

private fun DataInputStream.readText(): String? {
    val size = readInt()
    if (size < 0) return null
    val bytes = ByteArray(size)
    readFully(bytes)
    return String(bytes, Charsets.UTF_8)
}

private fun DataOutputStream.writeConstant(value: Any?) {
    when (value) {
        null -> writeByte(0)
        is Boolean -> { writeByte('Z'.code); writeBoolean(value) }
        is Byte -> { writeByte('B'.code); writeByte(value.toInt()) }
        is Short -> { writeByte('S'.code); writeShort(value.toInt()) }
        is Char -> { writeByte('C'.code); writeChar(value.code) }
        is Int -> { writeByte('I'.code); writeInt(value) }
        is Long -> { writeByte('J'.code); writeLong(value) }
        is Float -> { writeByte('F'.code); writeFloat(value) }
        is Double -> { writeByte('D'.code); writeDouble(value) }
        is String -> { writeByte('T'.code); writeText(value) }
        else -> error("Unexpected stub constant $value of ${value.javaClass}")
    }
}

private fun DataInputStream.readConstant(): Any? = when (val tag = readByte().toInt()) {
    0 -> null
    'Z'.code -> readBoolean()
    'B'.code -> readByte()
    'S'.code -> readShort()
    'C'.code -> readChar()
    'I'.code -> readInt()
    'J'.code -> readLong()
    'F'.code -> readFloat()
    'D'.code -> readDouble()
    'T'.code -> readText()
    else -> error("Unexpected constant tag $tag")
}

/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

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
    /** Whether the class has a position; without one, members are ordered by name and descriptor. */
    val hasPosition: Boolean,
    val kdoc: String?,
    /** Nested classes by internal name: their offsets in this class's source file. */
    val nestedOffsets: Map<String, Int>,
    /** Every field by name. */
    val fields: Map<String, ClsFieldOrigin>,
    /** The methods with an `IrFunction` origin, by name and descriptor; the converter writes no stub for the others. */
    val methods: Map<String, ClsMethodOrigin>,
) {
    fun write(file: File) {
        file.parentFile.mkdirs()
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(VERSION)
            out.writeBoolean(isInner)
            out.writeByte(parentKind)
            out.writeBoolean(stripMetadata)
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
            }
            out.writeInt(methods.size)
            for ([key, method] in methods) {
                out.writeText(key)
                out.writeBoolean(method.isOverride)
                out.writeInt(method.offset)
                out.writeText(method.kdoc)
                out.writeInt(method.parameterNames.size)
                method.parameterNames.forEach { out.writeText(it) }
            }
        }
    }

    companion object {
        private const val VERSION = 1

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
            val hasPosition = input.readBoolean()
            val kdoc = input.readText()
            val nested = LinkedHashMap<String, Int>()
            repeat(input.readInt()) { nested[input.readText()!!] = input.readInt() }
            val fields = LinkedHashMap<String, ClsFieldOrigin>()
            repeat(input.readInt()) {
                val name = input.readText()!!
                fields[name] = ClsFieldOrigin(input.readInt(), input.readText(), input.readConstant())
            }
            val methods = LinkedHashMap<String, ClsMethodOrigin>()
            repeat(input.readInt()) {
                val key = input.readText()!!
                val isOverride = input.readBoolean()
                val offset = input.readInt()
                val methodKdoc = input.readText()
                val names = List(input.readInt()) { input.readText()!! }
                methods[key] = ClsMethodOrigin(isOverride, offset, methodKdoc, names)
            }
            ClsClassOrigin(isInner, parentKind, stripMetadata, hasPosition, kdoc, nested, fields, methods)
        }

        fun fileOf(dir: File, internalName: String): File = File(dir, "$internalName.kapt_origin")
    }
}

internal class ClsFieldOrigin(
    val offset: Int,
    val kdoc: String?,
    /** The constant javac sees for the field in its stub (`ClsFirInitializers.stubConstant`), if any. */
    val stubConstant: Any?,
)

internal class ClsMethodOrigin(
    /** The converter adds `@Override` (`isJvmOverride`). */
    val isOverride: Boolean,
    val offset: Int,
    val kdoc: String?,
    /** The names `getParametersInfo` gives the stub's parameters, before the model makes them valid Java names. */
    val parameterNames: List<String>,
)

private fun DataOutputStream.writeText(text: String?) {
    if (text == null) {
        writeInt(-1)
    } else {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }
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

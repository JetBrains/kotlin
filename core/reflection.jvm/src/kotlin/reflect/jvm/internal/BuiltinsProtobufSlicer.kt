/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal

import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.builtins.BuiltInsBinaryVersion
import org.jetbrains.kotlin.metadata.deserialization.NameResolver
import org.jetbrains.kotlin.metadata.deserialization.NameResolverImpl
import java.io.ByteArrayInputStream
import java.io.InputStream

internal class UnparsedBuiltins(
    val classBytes: Map<String, ByteArraySlice>,
    val nameResolver: NameResolver,
)

internal class ByteArraySlice(val data: ByteArray, val offset: Int, val length: Int) {
    fun openStream(): InputStream = ByteArrayInputStream(data, offset, length)
}

private const val VARINT_WIRE_TYPE = 0
private const val INT64_WIRE_TYPE = 1
private const val LEN_WIRE_TYPE = 2
private const val INT32_WIRE_TYPE = 5

private const val STRINGS_FIELD_NUMBER = 1
private const val QUALIFIED_NAMES_FIELD_NUMBER = 2
private const val CLASS_FIELD_NUMBER = 4

private const val CLASS_FQ_NAME_FIELD_NUMBER = 3

internal fun InputStream.readBuiltinClassBytes(): UnparsedBuiltins? {
    val version = BuiltInsBinaryVersion.readFrom(this)
    if (!version.isCompatibleWithCurrentCompilerVersion()) return null
    return BuiltinsProtobufSlicer(this).readBuiltins()
}

private class BuiltinsProtobufSlicer(stream: InputStream) {
    private val bytes = stream.use { it.readBytes() }
    private var cur = 0

    private var strings: ProtoBuf.StringTable? = null
    private var qualifiedNames: ProtoBuf.QualifiedNameTable? = null

    private fun readVarint(): Int {
        var result = 0
        var shift = 0
        do {
            val byte = bytes[cur++].toInt()
            result = result or ((byte and 0x7F) shl shift)
            shift += 7
        } while (byte and 0x80 != 0)
        return result
    }

    private fun readClassName(limit: Int): Int {
        while (cur < limit) {
            val tag = readVarint()
            val wireType = tag and 0x07
            val fieldNumber = tag shr 3
            if (fieldNumber == CLASS_FQ_NAME_FIELD_NUMBER) {
                check(wireType == VARINT_WIRE_TYPE) { "Class.fq_name should have wire type 0 (varint): $wireType" }
                return readVarint()
            }
            when (wireType) {
                VARINT_WIRE_TYPE -> readVarint()
                INT64_WIRE_TYPE -> cur += 8
                LEN_WIRE_TYPE -> readVarint().let { cur += it }
                INT32_WIRE_TYPE -> cur += 4
                else -> error("Unsupported wire type in Class fields: $wireType (field $fieldNumber)")
            }
        }
        error("No Class.fq_name field found.")
    }

    fun readBuiltins(): UnparsedBuiltins {
        val classes = mutableListOf<Pair<Int, ByteArraySlice>>()

        // We're reading the PackageFragment protobuf message. We need to properly parse StringTable/QualifiedNameTable fields, create byte
        // array slices for all Class fields (but not parse them yet), and ignore the rest, as it's unused in kotlin-reflect.
        while (cur < bytes.size) {
            val tag = readVarint()
            val fieldNumber = tag shr 3
            val length = when (val wireType = tag and 0x07) {
                LEN_WIRE_TYPE -> readVarint()
                else -> error("Only LEN wire type is supported in PackageFragment fields: $wireType (field $fieldNumber)")
            }
            when (fieldNumber) {
                STRINGS_FIELD_NUMBER ->
                    strings = ProtoBuf.StringTable.parseFrom(ByteArrayInputStream(bytes, cur, length))
                QUALIFIED_NAMES_FIELD_NUMBER ->
                    qualifiedNames = ProtoBuf.QualifiedNameTable.parseFrom(ByteArrayInputStream(bytes, cur, length))
                CLASS_FIELD_NUMBER -> {
                    val savedPosition = cur
                    val classNameId = readClassName(cur + length)
                    cur = savedPosition
                    classes.add(classNameId to ByteArraySlice(bytes, cur, length))
                }
            }
            cur += length
        }

        val nameResolver = NameResolverImpl(
            strings ?: error("No PackageFragment.strings field found."),
            qualifiedNames ?: error("No PackageFragment.qualifiedNames field found."),
        )

        return UnparsedBuiltins(
            classes.associate { [id, slice] -> nameResolver.getQualifiedClassName(id) to slice },
            nameResolver,
        )
    }
}

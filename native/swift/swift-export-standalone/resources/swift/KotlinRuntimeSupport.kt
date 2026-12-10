/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:kotlin.Suppress("DEPRECATION_ERROR")

import kotlinx.cinterop.*
import kotlin.native.internal.ImportedBridge
import kotlin.native.internal.ExportedBridge
import platform.darwin.NSObject

/**
 * Universal Kotlin wrapper for a Swift error that crosses into Kotlin through a reverse bridge.
 * This is the symmetric counterpart of the Swift `KotlinError` struct.
 */
public class SwiftError internal constructor(
    internal val box: NSObject,
) : RuntimeException() {
    override val message: String? get() = box.description()
}

public fun throwableFromReverseBridge(ref: kotlin.native.internal.NativePtr): kotlin.Throwable {
    val throwable = kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as kotlin.Throwable
    kotlin.native.internal.ref.releaseExternalRCRef(ref)
    kotlin.native.internal.ref.disposeExternalRCRef(ref)
    return throwable
}

public fun throwErrorFromReverseBridge(errorRef: kotlinx.cinterop.COpaquePointer?) {
    if (errorRef == null) return
    throw throwableFromReverseBridge(errorRef.rawValue)
}

@ExportedBridge("SwiftError_create")
public fun SwiftError_create(box: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val boxObject = interpretObjCPointer<NSObject>(box)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(SwiftError(boxObject))
}

@ExportedBridge("SwiftError_retainedThrowableRef")
public fun SwiftError_retainedThrowableRef(ref: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val throwable = kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as? kotlin.Throwable ?: return kotlin.native.internal.NativePtr.NULL
    return kotlin.native.internal.ref.createRetainedExternalRCRef(throwable)
}

@ExportedBridge("SwiftError_unwrapBoxOrNull")
public fun SwiftError_unwrapBoxOrNull(ref: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val throwable = kotlin.native.internal.ref.dereferenceExternalRCRef(ref)
    return (throwable as? SwiftError)?.box?.objcPtr() ?: kotlin.native.internal.NativePtr.NULL
}

@ExportedBridge("__root____getExceptionMessage__TypesOfArguments__ExportedKotlinPackages_kotlin_Exception__")
public fun __root____getExceptionMessage__TypesOfArguments__ExportedKotlinPackages_kotlin_Exception__(exception: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __exception = kotlin.native.internal.ref.dereferenceExternalRCRef(exception) as kotlin.Throwable
    val _result = __exception.message
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else _result.objcPtr()
}

// _KotlinBridgeable bridge functions for primitive types

@ExportedBridge("KotlinBridgeable_Int8_box")
public fun KotlinBridgeable_Int8_box(value: Byte): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Int8_unbox")
public fun KotlinBridgeable_Int8_unbox(ref: kotlin.native.internal.NativePtr): Byte {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Byte
}

@ExportedBridge("KotlinBridgeable_Int16_box")
public fun KotlinBridgeable_Int16_box(value: Short): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Int16_unbox")
public fun KotlinBridgeable_Int16_unbox(ref: kotlin.native.internal.NativePtr): Short {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Short
}

@ExportedBridge("KotlinBridgeable_Int32_box")
public fun KotlinBridgeable_Int32_box(value: Int): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Int32_unbox")
public fun KotlinBridgeable_Int32_unbox(ref: kotlin.native.internal.NativePtr): Int {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Int
}

@ExportedBridge("KotlinBridgeable_Int64_box")
public fun KotlinBridgeable_Int64_box(value: Long): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Int64_unbox")
public fun KotlinBridgeable_Int64_unbox(ref: kotlin.native.internal.NativePtr): Long {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Long
}

@ExportedBridge("KotlinBridgeable_UInt8_box")
public fun KotlinBridgeable_UInt8_box(value: UByte): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_UInt8_unbox")
public fun KotlinBridgeable_UInt8_unbox(ref: kotlin.native.internal.NativePtr): UByte {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as UByte
}

@ExportedBridge("KotlinBridgeable_UInt16_box")
public fun KotlinBridgeable_UInt16_box(value: UShort): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_UInt16_unbox")
public fun KotlinBridgeable_UInt16_unbox(ref: kotlin.native.internal.NativePtr): UShort {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as UShort
}

@ExportedBridge("KotlinBridgeable_UInt32_box")
public fun KotlinBridgeable_UInt32_box(value: UInt): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_UInt32_unbox")
public fun KotlinBridgeable_UInt32_unbox(ref: kotlin.native.internal.NativePtr): UInt {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as UInt
}

@ExportedBridge("KotlinBridgeable_UInt64_box")
public fun KotlinBridgeable_UInt64_box(value: ULong): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_UInt64_unbox")
public fun KotlinBridgeable_UInt64_unbox(ref: kotlin.native.internal.NativePtr): ULong {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as ULong
}

@ExportedBridge("KotlinBridgeable_Bool_box")
public fun KotlinBridgeable_Bool_box(value: Boolean): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Bool_unbox")
public fun KotlinBridgeable_Bool_unbox(ref: kotlin.native.internal.NativePtr): Boolean {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Boolean
}

@ExportedBridge("KotlinBridgeable_Float_box")
public fun KotlinBridgeable_Float_box(value: Float): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Float_unbox")
public fun KotlinBridgeable_Float_unbox(ref: kotlin.native.internal.NativePtr): Float {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Float
}

@ExportedBridge("KotlinBridgeable_Double_box")
public fun KotlinBridgeable_Double_box(value: Double): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Double_unbox")
public fun KotlinBridgeable_Double_unbox(ref: kotlin.native.internal.NativePtr): Double {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Double
}

@ExportedBridge("KotlinBridgeable_Char_box")
public fun KotlinBridgeable_Char_box(value: Char): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(value as kotlin.Any)
}

@ExportedBridge("KotlinBridgeable_Char_unbox")
public fun KotlinBridgeable_Char_unbox(ref: kotlin.native.internal.NativePtr): Char {
    return kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Char
}

// _KotlinBridgeable bridge functions for String

@ExportedBridge("KotlinBridgeable_String_box")
public fun KotlinBridgeable_String_box(value: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val str = interpretObjCPointer<String>(value)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(str)
}

@ExportedBridge("KotlinBridgeable_String_unbox")
public fun KotlinBridgeable_String_unbox(ref: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val str = kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as String
    return str.objcPtr()
}

// _KotlinBridgeable bridge functions for collection types

@ExportedBridge("KotlinBridgeable_Array_box")
public fun KotlinBridgeable_Array_box(value: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val list = interpretObjCPointer<List<*>>(value)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(list)
}

@ExportedBridge("KotlinBridgeable_Array_unbox")
public fun KotlinBridgeable_Array_unbox(ref: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val list = kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as List<*>
    return list.objcPtr()
}

@ExportedBridge("KotlinBridgeable_Set_box")
public fun KotlinBridgeable_Set_box(value: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val set = interpretObjCPointer<Set<*>>(value)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(set)
}

@ExportedBridge("KotlinBridgeable_Set_unbox")
public fun KotlinBridgeable_Set_unbox(ref: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val set = kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Set<*>
    return set.objcPtr()
}

@ExportedBridge("KotlinBridgeable_Dictionary_box")
public fun KotlinBridgeable_Dictionary_box(value: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val map = interpretObjCPointer<Map<*, *>>(value)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(map)
}

@ExportedBridge("KotlinBridgeable_Dictionary_unbox")
public fun KotlinBridgeable_Dictionary_unbox(ref: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val map = kotlin.native.internal.ref.dereferenceExternalRCRef(ref) as Map<*, *>
    return map.objcPtr()
}

// _KotlinBridgeable type-tag dispatch for __createBridgeable

@ExportedBridge("KotlinBridgeable_getTypeTag")
public fun KotlinBridgeable_getTypeTag(ref: kotlin.native.internal.NativePtr): Int {
    val obj = kotlin.native.internal.ref.dereferenceExternalRCRef(ref)
    return when (obj) {
        is String -> 1
        is Byte -> 2
        is Short -> 3
        is Int -> 4
        is Long -> 5
        is UByte -> 6
        is UShort -> 7
        is UInt -> 8
        is ULong -> 9
        is Boolean -> 10
        is Float -> 11
        is Double -> 12
        is List<*> -> 13
        is Set<*> -> 14
        is Map<*, *> -> 15
        is Char -> 16
        else -> 0
    }
}

// UnsafeExternalRef reference counting

@ExportedBridge("UnsafeExternalRef_retain")
public fun UnsafeExternalRef_retain(ref: kotlin.native.internal.NativePtr) {
    kotlin.native.internal.ref.retainExternalRCRef(ref)
}

@ExportedBridge("UnsafeExternalRef_release")
public fun UnsafeExternalRef_release(ref: kotlin.native.internal.NativePtr) {
    kotlin.native.internal.ref.releaseExternalRCRef(ref)
}

@ExportedBridge("UnsafeExternalRef_dispose")
public fun UnsafeExternalRef_dispose(ref: kotlin.native.internal.NativePtr) {
    kotlin.native.internal.ref.disposeExternalRCRef(ref)
}

@ExportedBridge("UnsafeExternalRef_releaseAndDispose")
public fun UnsafeExternalRef_releaseAndDispose(ref: kotlin.native.internal.NativePtr) {
    kotlin.native.internal.ref.releaseExternalRCRef(ref)
    kotlin.native.internal.ref.disposeExternalRCRef(ref)
}

@ImportedBridge("KotlinRuntimeSupport_linkAnchor")
internal external fun KotlinRuntimeSupport_linkAnchor()

@ExportedBridge("KotlinRuntimeSupport_ensureLinked")
public fun KotlinRuntimeSupport_ensureLinked() {
    KotlinRuntimeSupport_linkAnchor()
}

@ExportedBridge("_kotlin_swift_Iterator_hasNext")
public fun Iterator_hasNext(self: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.Iterator<kotlin.Any?>
    return __self.hasNext()
}

@ExportedBridge("_kotlin_swift_Iterator_next")
public fun Iterator_next(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.Iterator<kotlin.Any?>
    val _result = __self.next()
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("_kotlin_swift_Collection_iterator")
public fun Collection_iterator(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.Collection<kotlin.Any?>
    return kotlin.native.internal.ref.createRetainedExternalRCRef(__self.iterator())
}

@ExportedBridge("_kotlin_swift_List_size_get")
public fun List_size_get(self: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.List<kotlin.Any?>
    return __self.size
}

@ExportedBridge("_kotlin_swift_List_get")
public fun List_get(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.List<kotlin.Any?>
    val _result = __self.get(index)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("_kotlin_swift_MutableList_set")
public fun MutableList_set(self: kotlin.native.internal.NativePtr, index: Int, element: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.MutableList<kotlin.Any?>
    val __element = if (element == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(element) as kotlin.Any
    val _result = __self.set(index, __element)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("_kotlin_swift_List_subList")
public fun List_subList(self: kotlin.native.internal.NativePtr, fromIndex: Int, toIndex: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.List<kotlin.Any?>
    val _result = __self.subList(fromIndex, toIndex)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

private class ReadonlyList<T>(list: List<T>): List<T> by list

@ExportedBridge("_kotlin_swift_SubList_set")
public fun SubList_set(self: kotlin.native.internal.NativePtr, index: Int, element: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.List<kotlin.Any?>
    val __element = if (element == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(element) as kotlin.Any
    val mutableList = if (__self is MutableList) __self else __self.toMutableList()
    mutableList.set(index, __element)
    val subList = if (__self is MutableList) __self else ReadonlyList(mutableList)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(subList)
}

@ExportedBridge("_kotlin_swift_SubList_setAll")
public fun SubList_setAll(self: kotlin.native.internal.NativePtr, index: Int, elements: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.collections.List<kotlin.Any?>
    val __elements = kotlin.native.internal.ref.dereferenceExternalRCRef(elements) as kotlin.collections.List<kotlin.Any?>
    val mutableList = if (__self is MutableList) __self else __self.toMutableList()
    __elements.forEachIndexed { i, element ->
        mutableList.set(index + i, element)
    }
    val subList = if (__self is MutableList) __self else ReadonlyList(mutableList)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(subList)
}

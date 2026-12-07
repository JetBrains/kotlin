@file:kotlin.Suppress("DEPRECATION_ERROR")

import kotlin.native.internal.ExportedBridge
import kotlinx.cinterop.*

@ExportedBridge("__root___accept__TypesOfArguments__Swift_ClosedRange_Swift_Int32___")
public fun __root___accept__TypesOfArguments__Swift_ClosedRange_Swift_Int32___(range: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __range = kotlin.native.internal.ref.dereferenceExternalRCRef(range) as kotlin.ranges.IntRange
    val _result = accept(__range)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___acceptClosed__TypesOfArguments__Swift_ClosedRange_Swift_Int32___")
public fun __root___acceptClosed__TypesOfArguments__Swift_ClosedRange_Swift_Int32___(range: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __range = kotlin.native.internal.ref.dereferenceExternalRCRef(range) as kotlin.ranges.IntRange
    val _result = acceptClosed(__range)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___acceptStarProjected__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_ranges_ClosedRange__")
public fun __root___acceptStarProjected__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_ranges_ClosedRange__(range: kotlin.native.internal.NativePtr): Boolean {
    val __range = kotlin.native.internal.ref.dereferenceExternalRCRef(range) as kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>
    acceptStarProjected(__range)
    return true
}

@ExportedBridge("__root___bar")
public fun __root___bar(): kotlin.native.internal.NativePtr {
    val _result = bar()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___baz")
public fun __root___baz(): kotlin.native.internal.NativePtr {
    val _result = baz()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___foo")
public fun __root___foo(): kotlin.native.internal.NativePtr {
    val _result = foo()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___foo_opt")
public fun __root___foo_opt(): kotlin.native.internal.NativePtr {
    val _result = foo_opt()
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnStarProjected")
public fun __root___returnStarProjected(): kotlin.native.internal.NativePtr {
    val _result = returnStarProjected()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___unsupported")
public fun __root___unsupported(): kotlin.native.internal.NativePtr {
    val _result = unsupported()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("kotlin_ranges_closedRange_create_int_simple")
fun kotlin_ranges_closedRange_create_int_simple(start: Int, end: Int): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(start .. end)
}

@ExportedBridge("kotlin_ranges_closedRange_getEndInclusive_int_simple")
fun kotlin_ranges_closedRange_getEndInclusive_int_simple(nativePtr: kotlin.native.internal.NativePtr): Int {
    val closedRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as ClosedRange<Int>
    return closedRange.endInclusive
}

@ExportedBridge("kotlin_ranges_closedRange_getStart_int_simple")
fun kotlin_ranges_closedRange_getStart_int_simple(nativePtr: kotlin.native.internal.NativePtr): Int {
    val closedRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as ClosedRange<Int>
    return closedRange.start
}

@ExportedBridge("kotlin_ranges_intRange_create_int_simple")
fun kotlin_ranges_intRange_create_int_simple(start: Int, end: Int): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(start .. end)
}

@ExportedBridge("kotlin_ranges_intRange_getEndInclusive_int_simple")
fun kotlin_ranges_intRange_getEndInclusive_int_simple(nativePtr: kotlin.native.internal.NativePtr): Int {
    val intRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as IntRange
    return intRange.endInclusive
}

@ExportedBridge("kotlin_ranges_intRange_getStart_int_simple")
fun kotlin_ranges_intRange_getStart_int_simple(nativePtr: kotlin.native.internal.NativePtr): Int {
    val intRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as IntRange
    return intRange.start
}

@ExportedBridge("kotlin_ranges_longRange_create_long_simple")
fun kotlin_ranges_longRange_create_long_simple(start: Long, end: Long): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(start .. end)
}

@ExportedBridge("kotlin_ranges_longRange_getEndInclusive_long_simple")
fun kotlin_ranges_longRange_getEndInclusive_long_simple(nativePtr: kotlin.native.internal.NativePtr): Long {
    val longRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as LongRange
    return longRange.endInclusive
}

@ExportedBridge("kotlin_ranges_longRange_getStart_long_simple")
fun kotlin_ranges_longRange_getStart_long_simple(nativePtr: kotlin.native.internal.NativePtr): Long {
    val longRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as LongRange
    return longRange.start
}

@ExportedBridge("kotlin_ranges_openEndRange_create_int_simple")
fun kotlin_ranges_openEndRange_create_int_simple(start: Int, end: Int): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(start ..< end)
}

@ExportedBridge("kotlin_ranges_openEndRange_create_long_simple")
fun kotlin_ranges_openEndRange_create_long_simple(start: Long, end: Long): kotlin.native.internal.NativePtr {
    return kotlin.native.internal.ref.createRetainedExternalRCRef(start ..< end)
}

@ExportedBridge("kotlin_ranges_openEndRange_getEndExclusive_int_simple")
fun kotlin_ranges_openEndRange_getEndExclusive_int_simple(nativePtr: kotlin.native.internal.NativePtr): Int {
    val openEndRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as OpenEndRange<Int>
    return openEndRange.endExclusive
}

@ExportedBridge("kotlin_ranges_openEndRange_getEndExclusive_long_simple")
fun kotlin_ranges_openEndRange_getEndExclusive_long_simple(nativePtr: kotlin.native.internal.NativePtr): Long {
    val openEndRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as OpenEndRange<Long>
    return openEndRange.endExclusive
}

@ExportedBridge("kotlin_ranges_openEndRange_getStart_int_simple")
fun kotlin_ranges_openEndRange_getStart_int_simple(nativePtr: kotlin.native.internal.NativePtr): Int {
    val openEndRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as OpenEndRange<Int>
    return openEndRange.start
}

@ExportedBridge("kotlin_ranges_openEndRange_getStart_long_simple")
fun kotlin_ranges_openEndRange_getStart_long_simple(nativePtr: kotlin.native.internal.NativePtr): Long {
    val openEndRange = kotlin.native.internal.ref.dereferenceExternalRCRef(nativePtr) as OpenEndRange<Long>
    return openEndRange.start
}

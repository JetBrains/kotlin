@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(kotlin.Comparable::class, "_ExportedKotlinPackages_kotlin_Comparable")

import kotlin.native.internal.objc.BindReverseBridgeToMethod
import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("kotlin_Comparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift")
internal external fun kotlin_Comparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int

@BindReverseBridgeToMethod(kotlin.Comparable::class, "compareTo")
public fun kotlin_Comparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse(self: kotlin.Comparable<kotlin.Any?>, other: kotlin.Any?): Int {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __other = if (other == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(other)
    val _result = kotlin_Comparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(__self, __other)
    return _result
}

@ImportedBridge("kotlin_ranges_ClosedRange_endInclusive_get__reverse_swift")
internal external fun kotlin_ranges_ClosedRange_endInclusive_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(kotlin.ranges.ClosedRange::class, "<get-endInclusive>")
public fun kotlin_ranges_ClosedRange_endInclusive_get__reverse(self: kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>): kotlin.Comparable<kotlin.Any?> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = kotlin_ranges_ClosedRange_endInclusive_get__reverse_swift(__self)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Comparable<kotlin.Any?>
}

@ImportedBridge("kotlin_ranges_ClosedRange_isEmpty__reverse_swift")
internal external fun kotlin_ranges_ClosedRange_isEmpty__reverse_swift(self: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(kotlin.ranges.ClosedRange::class, "isEmpty")
public fun kotlin_ranges_ClosedRange_isEmpty__reverse(self: kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>): Boolean {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = kotlin_ranges_ClosedRange_isEmpty__reverse_swift(__self)
    return _result
}

@ImportedBridge("kotlin_ranges_ClosedRange_start_get__reverse_swift")
internal external fun kotlin_ranges_ClosedRange_start_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(kotlin.ranges.ClosedRange::class, "<get-start>")
public fun kotlin_ranges_ClosedRange_start_get__reverse(self: kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>): kotlin.Comparable<kotlin.Any?> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = kotlin_ranges_ClosedRange_start_get__reverse_swift(__self)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Comparable<kotlin.Any?>
}

@ImportedBridge("kotlin_ranges_OpenEndRange_endExclusive_get__reverse_swift")
internal external fun kotlin_ranges_OpenEndRange_endExclusive_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(kotlin.ranges.OpenEndRange::class, "<get-endExclusive>")
public fun kotlin_ranges_OpenEndRange_endExclusive_get__reverse(self: kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>): kotlin.Comparable<kotlin.Any?> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = kotlin_ranges_OpenEndRange_endExclusive_get__reverse_swift(__self)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Comparable<kotlin.Any?>
}

@ImportedBridge("kotlin_ranges_OpenEndRange_isEmpty__reverse_swift")
internal external fun kotlin_ranges_OpenEndRange_isEmpty__reverse_swift(self: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(kotlin.ranges.OpenEndRange::class, "isEmpty")
public fun kotlin_ranges_OpenEndRange_isEmpty__reverse(self: kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>): Boolean {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = kotlin_ranges_OpenEndRange_isEmpty__reverse_swift(__self)
    return _result
}

@ImportedBridge("kotlin_ranges_OpenEndRange_start_get__reverse_swift")
internal external fun kotlin_ranges_OpenEndRange_start_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(kotlin.ranges.OpenEndRange::class, "<get-start>")
public fun kotlin_ranges_OpenEndRange_start_get__reverse(self: kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>): kotlin.Comparable<kotlin.Any?> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = kotlin_ranges_OpenEndRange_start_get__reverse_swift(__self)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Comparable<kotlin.Any?>
}

@ExportedBridge("kotlin_Comparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun kotlin_Comparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.Comparable<kotlin.Any?>
    val __other = if (other == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(other) as kotlin.Any
    val _result = __self.compareTo(__other)
    return _result
}

@ExportedBridge("kotlin_ranges_ClosedRange_endInclusive_get")
public fun kotlin_ranges_ClosedRange_endInclusive_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.endInclusive
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("kotlin_ranges_ClosedRange_isEmpty")
public fun kotlin_ranges_ClosedRange_isEmpty(self: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.isEmpty()
    return _result
}

@ExportedBridge("kotlin_ranges_ClosedRange_isEmpty_direct", nonVirtualTargetMethod = "isEmpty")
public fun kotlin_ranges_ClosedRange_isEmpty_direct(self: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.isEmpty()
    return _result
}

@ExportedBridge("kotlin_ranges_ClosedRange_start_get")
public fun kotlin_ranges_ClosedRange_start_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.ClosedRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.start
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("kotlin_ranges_OpenEndRange_endExclusive_get")
public fun kotlin_ranges_OpenEndRange_endExclusive_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.endExclusive
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("kotlin_ranges_OpenEndRange_isEmpty")
public fun kotlin_ranges_OpenEndRange_isEmpty(self: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.isEmpty()
    return _result
}

@ExportedBridge("kotlin_ranges_OpenEndRange_isEmpty_direct", nonVirtualTargetMethod = "isEmpty")
public fun kotlin_ranges_OpenEndRange_isEmpty_direct(self: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.isEmpty()
    return _result
}

@ExportedBridge("kotlin_ranges_OpenEndRange_start_get")
public fun kotlin_ranges_OpenEndRange_start_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as kotlin.ranges.OpenEndRange<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.start
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

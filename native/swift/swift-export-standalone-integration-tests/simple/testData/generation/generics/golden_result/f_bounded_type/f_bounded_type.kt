@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(BaseClass::class, "14f_bounded_type9BaseClassC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ConcreteSelfReferencing::class, "14f_bounded_type23ConcreteSelfReferencingC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Msg::class, "14f_bounded_type3MsgC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Msg.Builder::class, "14f_bounded_type3MsgC7BuilderC")
@file:kotlin.native.internal.objc.BindClassToObjCName(SelfReferencing::class, "14f_bounded_type15SelfReferencingC")
@file:kotlin.native.internal.objc.BindClassToObjCName(MyComparable::class, "_f_bounded_type_MyComparable")

import kotlin.native.internal.objc.BindReverseBridgeToMethod
import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("MyComparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift")
internal external fun MyComparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int

@BindReverseBridgeToMethod(MyComparable::class, "compareTo")
public fun MyComparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse(self: MyComparable<kotlin.Any?>, other: kotlin.Any?): Int {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __other = if (other == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(other)
    val _result = MyComparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(__self, __other)
    return _result
}

@ImportedBridge("SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing____reverse_swift")
internal external fun SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing____reverse_swift(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int

@BindReverseBridgeToMethod(SelfReferencing::class, "compareTo")
public fun SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing____reverse(self: MyComparable<kotlin.Any?>, other: SelfReferencing<*>): Int {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __other = kotlin.native.internal.ref.createRetainedExternalRCRef(other)
    val _result = SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing____reverse_swift(__self, __other)
    return _result
}

@ExportedBridge("BaseClass_v_get")
public fun BaseClass_v_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as BaseClass<*>
    val _result = __self.v
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("MyComparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun MyComparable_compareTo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as MyComparable<kotlin.Any?>
    val __other = if (other == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(other) as kotlin.Any
    val _result = __self.compareTo(__other)
    return _result
}

@ExportedBridge("SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing__")
public fun SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing__(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as MyComparable<kotlin.Any?>
    val __other = kotlin.native.internal.ref.dereferenceExternalRCRef(other) as SelfReferencing<*>
    val _result = __self.compareTo(__other)
    return _result
}

@ExportedBridge("SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing___direct", nonVirtualTargetMethod = "compareTo")
public fun SelfReferencing_compareTo__TypesOfArguments__f_bounded_type_SelfReferencing___direct(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as MyComparable<kotlin.Any?>
    val __other = kotlin.native.internal.ref.dereferenceExternalRCRef(other) as SelfReferencing<*>
    val _result = __self.compareTo(__other)
    return _result
}

@ExportedBridge("__root___ConcreteSelfReferencing_init_allocate")
public fun __root___ConcreteSelfReferencing_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ConcreteSelfReferencing>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ConcreteSelfReferencing_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ConcreteSelfReferencing_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ConcreteSelfReferencing())
    return true
}

@ExportedBridge("__root___describe__TypesOfArguments__f_bounded_type_Msg__")
public fun __root___describe__TypesOfArguments__f_bounded_type_Msg__(m: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __m = kotlin.native.internal.ref.dereferenceExternalRCRef(m) as Msg<*, *>
    val _result = describe(__m)
    return _result.objcPtr()
}

@ExportedBridge("__root___describeBuilder__TypesOfArguments__f_bounded_type_Msg_Builder__")
public fun __root___describeBuilder__TypesOfArguments__f_bounded_type_Msg_Builder__(b: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __b = kotlin.native.internal.ref.dereferenceExternalRCRef(b) as Msg.Builder<*, *>
    val _result = describeBuilder(__b)
    return _result.objcPtr()
}

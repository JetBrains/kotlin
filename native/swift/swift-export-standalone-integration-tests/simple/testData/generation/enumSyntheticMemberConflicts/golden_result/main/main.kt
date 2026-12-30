@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(NotAnEnum::class, "4main9NotAnEnumC")

import kotlin.native.internal.ExportedBridge
import kotlinx.cinterop.*

@ExportedBridge("NotAnEnum_rawValue_get")
public fun NotAnEnum_rawValue_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as NotAnEnum
    val _result = __self.rawValue
    return _result.objcPtr()
}

@ExportedBridge("WithDescriptionFunction_A")
public fun WithDescriptionFunction_A(): kotlin.native.internal.NativePtr {
    val _result = WithDescriptionFunction.A
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("WithDescriptionFunction_description__TypesOfArguments__Swift_String__")
public fun WithDescriptionFunction_description__TypesOfArguments__Swift_String__(self: kotlin.native.internal.NativePtr, prefix: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as WithDescriptionFunction
    val __prefix = interpretObjCPointer<kotlin.String>(prefix)
    val _result = __self.description(__prefix)
    return _result.objcPtr()
}

@ExportedBridge("WithRawValueFunction_A")
public fun WithRawValueFunction_A(): kotlin.native.internal.NativePtr {
    val _result = WithRawValueFunction.A
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("WithRawValueFunction_rawValue__TypesOfArguments__Swift_String__")
public fun WithRawValueFunction_rawValue__TypesOfArguments__Swift_String__(self: kotlin.native.internal.NativePtr, prefix: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as WithRawValueFunction
    val __prefix = interpretObjCPointer<kotlin.String>(prefix)
    val _result = __self.rawValue(__prefix)
    return _result.objcPtr()
}

@ExportedBridge("WithRawValueProperty_A")
public fun WithRawValueProperty_A(): kotlin.native.internal.NativePtr {
    val _result = WithRawValueProperty.A
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___NotAnEnum_init_allocate")
public fun __root___NotAnEnum_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<NotAnEnum>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___NotAnEnum_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_String__")
public fun __root___NotAnEnum_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_String__(__kt: kotlin.native.internal.NativePtr, rawValue: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __rawValue = interpretObjCPointer<kotlin.String>(rawValue)
    kotlin.native.internal.initInstance(____kt, NotAnEnum(__rawValue))
    return true
}

@ExportedBridge("__root___WithDescriptionFunction_ordinal")
public fun __root___WithDescriptionFunction_ordinal(self: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as WithDescriptionFunction
    val _result = __self.ordinal
    return _result
}

@ExportedBridge("__root___WithRawValueFunction_ordinal")
public fun __root___WithRawValueFunction_ordinal(self: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as WithRawValueFunction
    val _result = __self.ordinal
    return _result
}

@ExportedBridge("__root___WithRawValueProperty_ordinal")
public fun __root___WithRawValueProperty_ordinal(self: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as WithRawValueProperty
    val _result = __self.ordinal
    return _result
}

@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingArithmetic::class, "4main18ThrowingArithmeticC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingGetter::class, "4main14ThrowingGetterC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingGetterWithSetter::class, "4main24ThrowingGetterWithSetterC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingSetter::class, "4main14ThrowingSetterC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingIndexed::class, "_main_ThrowingIndexed")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingIndexedWithSetter::class, "_main_ThrowingIndexedWithSetter")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingSetterIndexed::class, "_main_ThrowingSetterIndexed")

import kotlin.native.internal.objc.BindReverseBridgeToMethod
import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int, _out_error: kotlinx.cinterop.CPointer<kotlinx.cinterop.COpaquePointerVar>): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(ThrowingIndexedWithSetter::class, "get")
public fun ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32____reverse(self: ThrowingIndexedWithSetter, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    return kotlinx.cinterop.memScoped {
        val _out_error = alloc<kotlinx.cinterop.COpaquePointerVar>()
        val _result = ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index, _out_error.ptr)
        throwErrorFromReverseBridge(_out_error.value)
        interpretObjCPointer<kotlin.String>(_result)
    }
}

@ImportedBridge("ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift")
internal external fun ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(ThrowingIndexedWithSetter::class, "set")
public fun ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String____reverse(self: ThrowingIndexedWithSetter, index: Int, value: kotlin.String): Unit {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __value = value.objcPtr()
    val _result = ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(__self, index, __value)
    return run<Unit> { _result }
}

@ImportedBridge("ThrowingIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun ThrowingIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int, _out_error: kotlinx.cinterop.CPointer<kotlinx.cinterop.COpaquePointerVar>): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(ThrowingIndexed::class, "get")
public fun ThrowingIndexed_get__TypesOfArguments__Swift_Int32____reverse(self: ThrowingIndexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    return kotlinx.cinterop.memScoped {
        val _out_error = alloc<kotlinx.cinterop.COpaquePointerVar>()
        val _result = ThrowingIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index, _out_error.ptr)
        throwErrorFromReverseBridge(_out_error.value)
        interpretObjCPointer<kotlin.String>(_result)
    }
}

@ImportedBridge("ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(ThrowingSetterIndexed::class, "get")
public fun ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32____reverse(self: ThrowingSetterIndexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift")
internal external fun ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.CPointer<kotlinx.cinterop.COpaquePointerVar>): Boolean

@BindReverseBridgeToMethod(ThrowingSetterIndexed::class, "set")
public fun ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse(self: ThrowingSetterIndexed, index: Int, value: kotlin.String): Unit {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __value = value.objcPtr()
    return kotlinx.cinterop.memScoped {
        val _out_error = alloc<kotlinx.cinterop.COpaquePointerVar>()
        val _result = ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(__self, index, __value, _out_error.ptr)
        throwErrorFromReverseBridge(_out_error.value)
        run<Unit> { _result }
    }
}

@ExportedBridge("ThrowingArithmetic_compareTo__TypesOfArguments__main_ThrowingArithmetic__")
public fun ThrowingArithmetic_compareTo__TypesOfArguments__main_ThrowingArithmetic__(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingArithmetic
    val __other = kotlin.native.internal.ref.dereferenceExternalRCRef(other) as ThrowingArithmetic
    val ___out_error = _out_error
    try {
        val _result = __self.compareTo(__other)
        return _result
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return 0
    }
}

@ExportedBridge("ThrowingArithmetic_plus__TypesOfArguments__main_ThrowingArithmetic__")
public fun ThrowingArithmetic_plus__TypesOfArguments__main_ThrowingArithmetic__(self: kotlin.native.internal.NativePtr, other: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingArithmetic
    val __other = kotlin.native.internal.ref.dereferenceExternalRCRef(other) as ThrowingArithmetic
    val ___out_error = _out_error
    try {
        val _result = __self.plus(__other)
        return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingArithmetic_unaryMinus")
public fun ThrowingArithmetic_unaryMinus(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingArithmetic
    val ___out_error = _out_error
    try {
        val _result = __self.unaryMinus()
        return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingArithmetic_value_get")
public fun ThrowingArithmetic_value_get(self: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingArithmetic
    val _result = __self.value
    return _result
}

@ExportedBridge("ThrowingGetterWithSetter_get__TypesOfArguments__Swift_Int32__")
public fun ThrowingGetterWithSetter_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingGetterWithSetter
    val __index = index
    val ___out_error = _out_error
    try {
        val _result = __self.`get`(__index)
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingGetterWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun ThrowingGetterWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingGetterWithSetter
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    __self.`set`(__index, __value)
    return true
}

@ExportedBridge("ThrowingGetter_get__TypesOfArguments__Swift_Int32__")
public fun ThrowingGetter_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingGetter
    val __index = index
    val ___out_error = _out_error
    try {
        val _result = __self.`get`(__index)
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32__")
public fun ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingIndexedWithSetter
    val __index = index
    val ___out_error = _out_error
    try {
        val _result = __self.`get`(__index)
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingIndexedWithSetter
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    __self.`set`(__index, __value)
    return true
}

@ExportedBridge("ThrowingIndexed_get__TypesOfArguments__Swift_Int32__")
public fun ThrowingIndexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingIndexed
    val __index = index
    val ___out_error = _out_error
    try {
        val _result = __self.`get`(__index)
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32__")
public fun ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingSetterIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingSetterIndexed
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    val ___out_error = _out_error
    try {
        __self.`set`(__index, __value)
        return true
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return false
    }
}

@ExportedBridge("ThrowingSetter_get__TypesOfArguments__Swift_Int32__")
public fun ThrowingSetter_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingSetter
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("ThrowingSetter_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun ThrowingSetter_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingSetter
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    val ___out_error = _out_error
    try {
        __self.`set`(__index, __value)
        return true
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return false
    }
}

@ExportedBridge("__root___ThrowingArithmetic_init_allocate")
public fun __root___ThrowingArithmetic_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ThrowingArithmetic>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ThrowingArithmetic_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__")
public fun __root___ThrowingArithmetic_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt: kotlin.native.internal.NativePtr, value: Int): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __value = value
    kotlin.native.internal.initInstance(____kt, ThrowingArithmetic(__value))
    return true
}

@ExportedBridge("__root___ThrowingGetterWithSetter_init_allocate")
public fun __root___ThrowingGetterWithSetter_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ThrowingGetterWithSetter>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ThrowingGetterWithSetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ThrowingGetterWithSetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ThrowingGetterWithSetter())
    return true
}

@ExportedBridge("__root___ThrowingGetter_init_allocate")
public fun __root___ThrowingGetter_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ThrowingGetter>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ThrowingGetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ThrowingGetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ThrowingGetter())
    return true
}

@ExportedBridge("__root___ThrowingSetter_init_allocate")
public fun __root___ThrowingSetter_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ThrowingSetter>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ThrowingSetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ThrowingSetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ThrowingSetter())
    return true
}

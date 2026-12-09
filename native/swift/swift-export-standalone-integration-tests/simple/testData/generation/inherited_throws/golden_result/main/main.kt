@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(Base::class, "4main4BaseC")
@file:kotlin.native.internal.objc.BindClassToObjCName(FinalKotlinSubclass::class, "4main19FinalKotlinSubclassC")
@file:kotlin.native.internal.objc.BindClassToObjCName(GrandSubclass::class, "4main13GrandSubclassC")
@file:kotlin.native.internal.objc.BindClassToObjCName(InterfaceImpl::class, "4main13InterfaceImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(KotlinSubclass::class, "4main14KotlinSubclassC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ThrowingInterface::class, "_main_ThrowingInterface")

import kotlin.native.internal.objc.BindReverseBridgeToMethod
import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("Base_foo__reverse_swift")
internal external fun Base_foo__reverse_swift(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.CPointer<kotlinx.cinterop.COpaquePointerVar>): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Base::class, "foo")
public fun Base_foo__reverse(self: Base): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    return kotlinx.cinterop.memScoped {
        val _out_error = alloc<kotlinx.cinterop.COpaquePointerVar>()
        val _result = Base_foo__reverse_swift(__self, _out_error.ptr)
        throwErrorFromReverseBridge(_out_error.value)
        interpretObjCPointer<kotlin.String>(_result)
    }
}

@ImportedBridge("KotlinSubclass_foo__reverse_swift")
internal external fun KotlinSubclass_foo__reverse_swift(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.CPointer<kotlinx.cinterop.COpaquePointerVar>): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(KotlinSubclass::class, "foo")
public fun KotlinSubclass_foo__reverse(self: KotlinSubclass): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    return kotlinx.cinterop.memScoped {
        val _out_error = alloc<kotlinx.cinterop.COpaquePointerVar>()
        val _result = KotlinSubclass_foo__reverse_swift(__self, _out_error.ptr)
        throwErrorFromReverseBridge(_out_error.value)
        interpretObjCPointer<kotlin.String>(_result)
    }
}

@ImportedBridge("ThrowingInterface_bar__reverse_swift")
internal external fun ThrowingInterface_bar__reverse_swift(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.CPointer<kotlinx.cinterop.COpaquePointerVar>): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(ThrowingInterface::class, "bar")
public fun ThrowingInterface_bar__reverse(self: ThrowingInterface): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    return kotlinx.cinterop.memScoped {
        val _out_error = alloc<kotlinx.cinterop.COpaquePointerVar>()
        val _result = ThrowingInterface_bar__reverse_swift(__self, _out_error.ptr)
        throwErrorFromReverseBridge(_out_error.value)
        interpretObjCPointer<kotlin.String>(_result)
    }
}

@ExportedBridge("Base_foo")
public fun Base_foo(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Base
    val ___out_error = _out_error
    try {
        val _result = __self.foo()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("Base_foo_direct", nonVirtualTargetMethod = "foo")
public fun Base_foo_direct(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Base
    val ___out_error = _out_error
    try {
        val _result = __self.foo()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("FinalKotlinSubclass_foo")
public fun FinalKotlinSubclass_foo(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as FinalKotlinSubclass
    val ___out_error = _out_error
    try {
        val _result = __self.foo()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("GrandSubclass_foo")
public fun GrandSubclass_foo(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as GrandSubclass
    val ___out_error = _out_error
    try {
        val _result = __self.foo()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("InterfaceImpl_bar")
public fun InterfaceImpl_bar(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as InterfaceImpl
    val ___out_error = _out_error
    try {
        val _result = __self.bar()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("KotlinSubclass_foo")
public fun KotlinSubclass_foo(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as KotlinSubclass
    val ___out_error = _out_error
    try {
        val _result = __self.foo()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("KotlinSubclass_foo_direct", nonVirtualTargetMethod = "foo")
public fun KotlinSubclass_foo_direct(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as KotlinSubclass
    val ___out_error = _out_error
    try {
        val _result = __self.foo()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("ThrowingInterface_bar")
public fun ThrowingInterface_bar(self: kotlin.native.internal.NativePtr, _out_error: kotlinx.cinterop.COpaquePointerVar): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ThrowingInterface
    val ___out_error = _out_error
    try {
        val _result = __self.bar()
        return _result.objcPtr()
    } catch (error: Throwable) {
        ___out_error.value = StableRef.create(error).asCPointer()
        return kotlin.native.internal.NativePtr.NULL
    }
}

@ExportedBridge("__root___Base_init_allocate")
public fun __root___Base_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Base>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Base_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___Base_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Base())
    return true
}

@ExportedBridge("__root___FinalKotlinSubclass_init_allocate")
public fun __root___FinalKotlinSubclass_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<FinalKotlinSubclass>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___FinalKotlinSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___FinalKotlinSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, FinalKotlinSubclass())
    return true
}

@ExportedBridge("__root___GrandSubclass_init_allocate")
public fun __root___GrandSubclass_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<GrandSubclass>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___GrandSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___GrandSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, GrandSubclass())
    return true
}

@ExportedBridge("__root___InterfaceImpl_init_allocate")
public fun __root___InterfaceImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<InterfaceImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___InterfaceImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___InterfaceImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, InterfaceImpl())
    return true
}

@ExportedBridge("__root___KotlinSubclass_init_allocate")
public fun __root___KotlinSubclass_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<KotlinSubclass>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___KotlinSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___KotlinSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, KotlinSubclass())
    return true
}

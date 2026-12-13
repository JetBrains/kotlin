@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(AbstractBase::class, "4main12AbstractBaseC")
@file:kotlin.native.internal.objc.BindClassToObjCName(AbstractImpl::class, "4main12AbstractImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Base::class, "4main4BaseC")
@file:kotlin.native.internal.objc.BindClassToObjCName(DefaultIndexedImpl::class, "4main18DefaultIndexedImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Derived::class, "4main7DerivedC")
@file:kotlin.native.internal.objc.BindClassToObjCName(DerivedDefaultIndexedImpl::class, "4main25DerivedDefaultIndexedImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(DerivedIndexedImpl::class, "4main18DerivedIndexedImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(DerivedReadWriteIndexedImpl::class, "4main27DerivedReadWriteIndexedImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(GrandDerived::class, "4main12GrandDerivedC")
@file:kotlin.native.internal.objc.BindClassToObjCName(IndexedDerived::class, "4main14IndexedDerivedC")
@file:kotlin.native.internal.objc.BindClassToObjCName(IndexedImpl::class, "4main11IndexedImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Overloading::class, "4main11OverloadingC")
@file:kotlin.native.internal.objc.BindClassToObjCName(DefaultIndexed::class, "_main_DefaultIndexed")
@file:kotlin.native.internal.objc.BindClassToObjCName(DerivedDefaultIndexed::class, "_main_DerivedDefaultIndexed")
@file:kotlin.native.internal.objc.BindClassToObjCName(DerivedIndexed::class, "_main_DerivedIndexed")
@file:kotlin.native.internal.objc.BindClassToObjCName(DerivedReadWriteIndexed::class, "_main_DerivedReadWriteIndexed")
@file:kotlin.native.internal.objc.BindClassToObjCName(Indexed::class, "_main_Indexed")

import kotlin.native.internal.objc.BindReverseBridgeToMethod
import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("AbstractBase_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun AbstractBase_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(AbstractBase::class, "get")
public fun AbstractBase_get__TypesOfArguments__Swift_Int32____reverse(self: AbstractBase, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = AbstractBase_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("Base_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun Base_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Base::class, "get")
public fun Base_get__TypesOfArguments__Swift_Int32____reverse(self: Base, index: Int): kotlin.Any {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = Base_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Any
}

@ImportedBridge("DefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun DefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(DefaultIndexed::class, "get")
public fun DefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse(self: DefaultIndexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = DefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(DerivedDefaultIndexed::class, "get")
public fun DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse(self: DerivedDefaultIndexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("DerivedIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun DerivedIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(DerivedIndexed::class, "get")
public fun DerivedIndexed_get__TypesOfArguments__Swift_Int32____reverse(self: DerivedIndexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = DerivedIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(DerivedReadWriteIndexed::class, "get")
public fun DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32____reverse(self: DerivedReadWriteIndexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift")
internal external fun DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(DerivedReadWriteIndexed::class, "set")
public fun DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse(self: DerivedReadWriteIndexed, index: Int, value: kotlin.String): Unit {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __value = value.objcPtr()
    val _result = DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(__self, index, __value)
    return run<Unit> { _result }
}

@ImportedBridge("Derived_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun Derived_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Derived::class, "get")
public fun Derived_get__TypesOfArguments__Swift_Int32____reverse(self: Derived, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = Derived_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("Indexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
internal external fun Indexed_get__TypesOfArguments__Swift_Int32____reverse_swift(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Indexed::class, "get")
public fun Indexed_get__TypesOfArguments__Swift_Int32____reverse(self: Indexed, index: Int): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = Indexed_get__TypesOfArguments__Swift_Int32____reverse_swift(__self, index)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ExportedBridge("AbstractBase_get__TypesOfArguments__Swift_Int32__")
public fun AbstractBase_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as AbstractBase
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("AbstractImpl_get__TypesOfArguments__Swift_Int32__")
public fun AbstractImpl_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as AbstractImpl
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("Base_get__TypesOfArguments__Swift_Int32__")
public fun Base_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Base
    val __index = index
    val _result = __self.`get`(__index)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Base_get__TypesOfArguments__Swift_Int32___direct", nonVirtualTargetMethod = "get")
public fun Base_get__TypesOfArguments__Swift_Int32___direct(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Base
    val __index = index
    val _result = __self.`get`(__index)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("DefaultIndexed_get__TypesOfArguments__Swift_Int32__")
public fun DefaultIndexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DefaultIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DefaultIndexed_get__TypesOfArguments__Swift_Int32___direct", nonVirtualTargetMethod = "get")
public fun DefaultIndexed_get__TypesOfArguments__Swift_Int32___direct(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DefaultIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32__")
public fun DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedDefaultIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32___direct", nonVirtualTargetMethod = "get")
public fun DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32___direct(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedDefaultIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedIndexedImpl_get__TypesOfArguments__Swift_Int32__")
public fun DerivedIndexedImpl_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedIndexedImpl
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedIndexed_get__TypesOfArguments__Swift_Int32__")
public fun DerivedIndexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedReadWriteIndexedImpl_get__TypesOfArguments__Swift_Int32__")
public fun DerivedReadWriteIndexedImpl_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedReadWriteIndexedImpl
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedReadWriteIndexedImpl_last_get")
public fun DerivedReadWriteIndexedImpl_last_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedReadWriteIndexedImpl
    val _result = __self.last
    return _result.objcPtr()
}

@ExportedBridge("DerivedReadWriteIndexedImpl_last_set__TypesOfArguments__Swift_String__")
public fun DerivedReadWriteIndexedImpl_last_set__TypesOfArguments__Swift_String__(self: kotlin.native.internal.NativePtr, newValue: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedReadWriteIndexedImpl
    val __newValue = interpretObjCPointer<kotlin.String>(newValue)
    __self.last = __newValue
    return true
}

@ExportedBridge("DerivedReadWriteIndexedImpl_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun DerivedReadWriteIndexedImpl_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedReadWriteIndexedImpl
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    __self.`set`(__index, __value)
    return true
}

@ExportedBridge("DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32__")
public fun DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedReadWriteIndexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as DerivedReadWriteIndexed
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    __self.`set`(__index, __value)
    return true
}

@ExportedBridge("Derived_get__TypesOfArguments__Swift_Int32__")
public fun Derived_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Derived
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("Derived_get__TypesOfArguments__Swift_Int32___direct", nonVirtualTargetMethod = "get")
public fun Derived_get__TypesOfArguments__Swift_Int32___direct(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Derived
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("GrandDerived_get__TypesOfArguments__Swift_Int32__")
public fun GrandDerived_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as GrandDerived
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("GrandDerived_set__TypesOfArguments__Swift_Int32_Swift_String__")
public fun GrandDerived_set__TypesOfArguments__Swift_Int32_Swift_String__(self: kotlin.native.internal.NativePtr, index: Int, value: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as GrandDerived
    val __index = index
    val __value = interpretObjCPointer<kotlin.String>(value)
    __self.`set`(__index, __value)
    return true
}

@ExportedBridge("IndexedDerived_get__TypesOfArguments__Swift_Int32__")
public fun IndexedDerived_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as IndexedDerived
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("IndexedImpl_get__TypesOfArguments__Swift_Int32__")
public fun IndexedImpl_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as IndexedImpl
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("Indexed_get__TypesOfArguments__Swift_Int32__")
public fun Indexed_get__TypesOfArguments__Swift_Int32__(self: kotlin.native.internal.NativePtr, index: Int): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Indexed
    val __index = index
    val _result = __self.`get`(__index)
    return _result.objcPtr()
}

@ExportedBridge("Overloading_get__TypesOfArguments__Swift_String__")
public fun Overloading_get__TypesOfArguments__Swift_String__(self: kotlin.native.internal.NativePtr, key: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Overloading
    val __key = interpretObjCPointer<kotlin.String>(key)
    val _result = __self.`get`(__key)
    return _result.objcPtr()
}

@ExportedBridge("__root___AbstractBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__", nonVirtualTargetMethod = "<init>")
public fun __root___AbstractBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, AbstractBase())
    return true
}

@ExportedBridge("__root___AbstractImpl_init_allocate")
public fun __root___AbstractImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<AbstractImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___AbstractImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___AbstractImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, AbstractImpl())
    return true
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

@ExportedBridge("__root___DefaultIndexedImpl_init_allocate")
public fun __root___DefaultIndexedImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<DefaultIndexedImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___DefaultIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___DefaultIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, DefaultIndexedImpl())
    return true
}

@ExportedBridge("__root___DerivedDefaultIndexedImpl_init_allocate")
public fun __root___DerivedDefaultIndexedImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<DerivedDefaultIndexedImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___DerivedDefaultIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___DerivedDefaultIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, DerivedDefaultIndexedImpl())
    return true
}

@ExportedBridge("__root___DerivedIndexedImpl_init_allocate")
public fun __root___DerivedIndexedImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<DerivedIndexedImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___DerivedIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___DerivedIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, DerivedIndexedImpl())
    return true
}

@ExportedBridge("__root___DerivedReadWriteIndexedImpl_init_allocate")
public fun __root___DerivedReadWriteIndexedImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<DerivedReadWriteIndexedImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___DerivedReadWriteIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___DerivedReadWriteIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, DerivedReadWriteIndexedImpl())
    return true
}

@ExportedBridge("__root___Derived_init_allocate")
public fun __root___Derived_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Derived>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Derived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___Derived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Derived())
    return true
}

@ExportedBridge("__root___GrandDerived_init_allocate")
public fun __root___GrandDerived_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<GrandDerived>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___GrandDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___GrandDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, GrandDerived())
    return true
}

@ExportedBridge("__root___IndexedDerived_init_allocate")
public fun __root___IndexedDerived_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<IndexedDerived>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___IndexedDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___IndexedDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, IndexedDerived())
    return true
}

@ExportedBridge("__root___IndexedImpl_init_allocate")
public fun __root___IndexedImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<IndexedImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___IndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___IndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, IndexedImpl())
    return true
}

@ExportedBridge("__root___Overloading_init_allocate")
public fun __root___Overloading_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Overloading>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Overloading_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___Overloading_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Overloading())
    return true
}

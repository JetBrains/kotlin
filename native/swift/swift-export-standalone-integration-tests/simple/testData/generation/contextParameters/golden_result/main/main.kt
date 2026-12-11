@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(Bar::class, "4main3BarC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Context::class, "4main7ContextC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ContextA::class, "4main8ContextAC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ContextB::class, "4main8ContextBC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Foo::class, "4main3FooC")

import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__")
internal external fun main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__(pointerToClosure: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr, _2: kotlin.native.internal.NativePtr, _3: Int, _4: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__")
internal external fun main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__(pointerToClosure: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr, _2: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__")
internal external fun main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__(pointerToClosure: kotlin.native.internal.NativePtr, ctx0: kotlin.native.internal.NativePtr, _2: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__")
internal external fun main_internal_functional_type_callee_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__(pointerToClosure: kotlin.native.internal.NativePtr, ctx0: kotlin.native.internal.NativePtr, ctx1: kotlin.native.internal.NativePtr, _3: Int, _4: kotlin.native.internal.NativePtr): Boolean

@ExportedBridge("Foo_bar__TypesOfArgumentsC1__main_Context_anyU20KotlinRuntimeSupport__KotlinBridgeable__")
public fun Foo_bar__TypesOfArgumentsC1__main_Context_anyU20KotlinRuntimeSupport__KotlinBridgeable__(self: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr, arg: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val __arg = kotlin.native.internal.ref.dereferenceExternalRCRef(arg) as kotlin.Any
    val _result = context(__ctx) { __self.bar(__arg) }
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Foo_baz_get__TypesOfArgumentsC1__main_Context__")
public fun Foo_baz_get__TypesOfArgumentsC1__main_Context__(self: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val _result = context(__ctx) { __self.baz }
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Foo_complexContextFunction__TypesOfArgumentsEC3__main_ContextA_main_Context_main_ContextB_Swift_String_Swift_Int32__")
public fun Foo_complexContextFunction__TypesOfArgumentsEC3__main_ContextA_main_Context_main_ContextB_Swift_String_Swift_Int32__(self: kotlin.native.internal.NativePtr, contextA: kotlin.native.internal.NativePtr, context: kotlin.native.internal.NativePtr, contextB: kotlin.native.internal.NativePtr, `receiver`: kotlin.native.internal.NativePtr, count: Int): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __contextA = kotlin.native.internal.ref.dereferenceExternalRCRef(contextA) as ContextA
    val __context = kotlin.native.internal.ref.dereferenceExternalRCRef(context) as Context
    val __contextB = kotlin.native.internal.ref.dereferenceExternalRCRef(contextB) as ContextB
    val __receiver = interpretObjCPointer<kotlin.String>(`receiver`)
    val __count = count
    val _result = context(__contextA, __context, __contextB) { __self.run { __receiver.complexContextFunction(__count) } }
    return _result
}

@ExportedBridge("Foo_complexContextProperty_get__TypesOfArgumentsEC2__main_ContextB_main_ContextA_Swift_String__")
public fun Foo_complexContextProperty_get__TypesOfArgumentsEC2__main_ContextB_main_ContextA_Swift_String__(self: kotlin.native.internal.NativePtr, contextB: kotlin.native.internal.NativePtr, contextA: kotlin.native.internal.NativePtr, `receiver`: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __contextB = kotlin.native.internal.ref.dereferenceExternalRCRef(contextB) as ContextB
    val __contextA = kotlin.native.internal.ref.dereferenceExternalRCRef(contextA) as ContextA
    val __receiver = interpretObjCPointer<kotlin.String>(`receiver`)
    val _result = context(__contextB, __contextA) { __self.run { __receiver.complexContextProperty } }
    return _result
}

@ExportedBridge("Foo_complexContextProperty_set__TypesOfArgumentsEC2__main_ContextB_main_ContextA_Swift_String_Swift_Int32__")
public fun Foo_complexContextProperty_set__TypesOfArgumentsEC2__main_ContextB_main_ContextA_Swift_String_Swift_Int32__(self: kotlin.native.internal.NativePtr, contextB: kotlin.native.internal.NativePtr, contextA: kotlin.native.internal.NativePtr, `receiver`: kotlin.native.internal.NativePtr, value: Int): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __contextB = kotlin.native.internal.ref.dereferenceExternalRCRef(contextB) as ContextB
    val __contextA = kotlin.native.internal.ref.dereferenceExternalRCRef(contextA) as ContextA
    val __receiver = interpretObjCPointer<kotlin.String>(`receiver`)
    val __value = value
    context(__contextB, __contextA) { __self.run { __receiver.complexContextProperty = __value } }
    return true
}

@ExportedBridge("Foo_foo__TypesOfArgumentsC1__main_Context__")
public fun Foo_foo__TypesOfArgumentsC1__main_Context__(self: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    context(__ctx) { __self.foo() }
    return true
}

@ExportedBridge("Foo_unnamedContextParametersFunction__TypesOfArgumentsC2__main_Context_main_ContextB__")
public fun Foo_unnamedContextParametersFunction__TypesOfArgumentsC2__main_Context_main_ContextB__(self: kotlin.native.internal.NativePtr, _0: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val ___0 = kotlin.native.internal.ref.dereferenceExternalRCRef(_0) as Context
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as ContextB
    context(___0, __ctx) { __self.unnamedContextParametersFunction() }
    return true
}

@ExportedBridge("Foo_unnamedContextParametersProperty_get__TypesOfArgumentsC2__main_ContextA_main_Context__")
public fun Foo_unnamedContextParametersProperty_get__TypesOfArgumentsC2__main_ContextA_main_Context__(self: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as ContextA
    val ___1 = kotlin.native.internal.ref.dereferenceExternalRCRef(_1) as Context
    val _result = context(__ctx, ___1) { __self.unnamedContextParametersProperty }
    return _result.objcPtr()
}

@ExportedBridge("Foo_unnamedContextParametersProperty_set__TypesOfArgumentsC2__main_ContextA_main_Context_Swift_String__")
public fun Foo_unnamedContextParametersProperty_set__TypesOfArgumentsC2__main_ContextA_main_Context_Swift_String__(self: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr, value: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Foo
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as ContextA
    val ___1 = kotlin.native.internal.ref.dereferenceExternalRCRef(_1) as Context
    val __value = interpretObjCPointer<kotlin.String>(value)
    context(__ctx, ___1) { __self.unnamedContextParametersProperty = __value }
    return true
}

@ExportedBridge("__root___Bar_init_allocate")
public fun __root___Bar_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Bar>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Bar_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___Bar_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Bar())
    return true
}

@ExportedBridge("__root___ContextA_init_allocate")
public fun __root___ContextA_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ContextA>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ContextA_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ContextA_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ContextA())
    return true
}

@ExportedBridge("__root___ContextB_init_allocate")
public fun __root___ContextB_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ContextB>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ContextB_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ContextB_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ContextB())
    return true
}

@ExportedBridge("__root___Context_init_allocate")
public fun __root___Context_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Context>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Context_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___Context_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Context())
    return true
}

@ExportedBridge("__root___Foo_get")
public fun __root___Foo_get(): kotlin.native.internal.NativePtr {
    val _result = Foo
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___bar__TypesOfArgumentsC1__main_Context_anyU20KotlinRuntimeSupport__KotlinBridgeable__")
public fun __root___bar__TypesOfArgumentsC1__main_Context_anyU20KotlinRuntimeSupport__KotlinBridgeable__(ctx: kotlin.native.internal.NativePtr, arg: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val __arg = kotlin.native.internal.ref.dereferenceExternalRCRef(arg) as kotlin.Any
    val _result = context(__ctx) { bar(__arg) }
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___baz_get__TypesOfArgumentsC1__main_Context__")
public fun __root___baz_get__TypesOfArgumentsC1__main_Context__(ctx: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val _result = context(__ctx) { baz }
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___combine__TypesOfArgumentsC1__main_Bar_main_Bar__")
public fun __root___combine__TypesOfArgumentsC1__main_Bar_main_Bar__(bar: kotlin.native.internal.NativePtr, bar2: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __bar = kotlin.native.internal.ref.dereferenceExternalRCRef(bar) as Bar
    val __bar2 = kotlin.native.internal.ref.dereferenceExternalRCRef(bar2) as Bar
    val _result = context(__bar) { combine(__bar2) }
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___combine__TypesOfArgumentsE__main_Bar_main_Bar__")
public fun __root___combine__TypesOfArgumentsE__main_Bar_main_Bar__(`receiver`: kotlin.native.internal.NativePtr, bar: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __receiver = kotlin.native.internal.ref.dereferenceExternalRCRef(`receiver`) as Bar
    val __bar = kotlin.native.internal.ref.dereferenceExternalRCRef(bar) as Bar
    val _result = __receiver.combine(__bar)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___combine__TypesOfArguments__main_Bar_main_Bar__")
public fun __root___combine__TypesOfArguments__main_Bar_main_Bar__(bar: kotlin.native.internal.NativePtr, bar2: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __bar = kotlin.native.internal.ref.dereferenceExternalRCRef(bar) as Bar
    val __bar2 = kotlin.native.internal.ref.dereferenceExternalRCRef(bar2) as Bar
    val _result = combine(__bar, __bar2)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___complexContextFunction__TypesOfArgumentsEC3__main_Context_main_ContextA_main_ContextB_Swift_String_Swift_Bool__")
public fun __root___complexContextFunction__TypesOfArgumentsEC3__main_Context_main_ContextA_main_ContextB_Swift_String_Swift_Bool__(context: kotlin.native.internal.NativePtr, contextA: kotlin.native.internal.NativePtr, contextB: kotlin.native.internal.NativePtr, `receiver`: kotlin.native.internal.NativePtr, yes: Boolean): Int {
    val __context = kotlin.native.internal.ref.dereferenceExternalRCRef(context) as Context
    val __contextA = kotlin.native.internal.ref.dereferenceExternalRCRef(contextA) as ContextA
    val __contextB = kotlin.native.internal.ref.dereferenceExternalRCRef(contextB) as ContextB
    val __receiver = interpretObjCPointer<kotlin.String>(`receiver`)
    val __yes = yes
    val _result = context(__context, __contextA, __contextB) { __receiver.complexContextFunction(__yes) }
    return _result
}

@ExportedBridge("__root___complexContextProperty_get__TypesOfArgumentsEC2__main_ContextA_main_ContextB_Swift_String__")
public fun __root___complexContextProperty_get__TypesOfArgumentsEC2__main_ContextA_main_ContextB_Swift_String__(contextA: kotlin.native.internal.NativePtr, contextB: kotlin.native.internal.NativePtr, `receiver`: kotlin.native.internal.NativePtr): Boolean {
    val __contextA = kotlin.native.internal.ref.dereferenceExternalRCRef(contextA) as ContextA
    val __contextB = kotlin.native.internal.ref.dereferenceExternalRCRef(contextB) as ContextB
    val __receiver = interpretObjCPointer<kotlin.String>(`receiver`)
    val _result = context(__contextA, __contextB) { __receiver.complexContextProperty }
    return _result
}

@ExportedBridge("__root___complexContextProperty_set__TypesOfArgumentsEC2__main_ContextA_main_ContextB_Swift_String_Swift_Bool__")
public fun __root___complexContextProperty_set__TypesOfArgumentsEC2__main_ContextA_main_ContextB_Swift_String_Swift_Bool__(contextA: kotlin.native.internal.NativePtr, contextB: kotlin.native.internal.NativePtr, `receiver`: kotlin.native.internal.NativePtr, value: Boolean): Boolean {
    val __contextA = kotlin.native.internal.ref.dereferenceExternalRCRef(contextA) as ContextA
    val __contextB = kotlin.native.internal.ref.dereferenceExternalRCRef(contextB) as ContextB
    val __receiver = interpretObjCPointer<kotlin.String>(`receiver`)
    val __value = value
    context(__contextA, __contextB) { __receiver.complexContextProperty = __value }
    return true
}

@ExportedBridge("__root___contextBlockA__TypesOfArguments__U2828main_ContextA_U20main_ContextBU29_U20Swift_Int32_U20Swift_StringU29202D_U20Swift_Void__")
public fun __root___contextBlockA__TypesOfArguments__U2828main_ContextA_U20main_ContextBU29_U20Swift_Int32_U20Swift_StringU29202D_U20Swift_Void__(block: kotlin.native.internal.NativePtr): Boolean {
    val __block = run {
        val closurePtr = block;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { ctx0: ContextA, ctx1: ContextB, arg0: Int, arg1: kotlin.String ->
            val _ctx0 = kotlin.native.internal.ref.createRetainedExternalRCRef(ctx0)
            val _ctx1 = kotlin.native.internal.ref.createRetainedExternalRCRef(ctx1)
            val _arg0 = arg0
            val _arg1 = arg1.objcPtr()
            val _result = main_internal_functional_type_callee_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__(closureBox.objcPtr(), _ctx0, _ctx1, _arg0, _arg1)
            run<Unit> { _result }
        }
    }
    contextBlockA(__block)
    return true
}

@ExportedBridge("__root___contextBlockB")
public fun __root___contextBlockB(): kotlin.native.internal.NativePtr {
    val _result = contextBlockB()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___contextBlockC__TypesOfArguments__U28main_Context_U20Swift_StringU29202D_U20Swift_Void__")
public fun __root___contextBlockC__TypesOfArguments__U28main_Context_U20Swift_StringU29202D_U20Swift_Void__(block: kotlin.native.internal.NativePtr): Boolean {
    val __block = run {
        val closurePtr = block;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { ctx0: Context, arg0: kotlin.String ->
            val _ctx0 = kotlin.native.internal.ref.createRetainedExternalRCRef(ctx0)
            val _arg0 = arg0.objcPtr()
            val _result = main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__(closureBox.objcPtr(), _ctx0, _arg0)
            run<Unit> { _result }
        }
    }
    contextBlockC(__block)
    return true
}

@ExportedBridge("__root___contextBlockD")
public fun __root___contextBlockD(): kotlin.native.internal.NativePtr {
    val _result = contextBlockD()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___foo__TypesOfArgumentsC1__main_Context__")
public fun __root___foo__TypesOfArgumentsC1__main_Context__(ctx: kotlin.native.internal.NativePtr): Boolean {
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    context(__ctx) { foo() }
    return true
}

@ExportedBridge("__root___plainBlockA__TypesOfArguments__U28main_ContextA_U20main_ContextB_U20Swift_Int32_U20Swift_StringU29202D_U20Swift_Void__")
public fun __root___plainBlockA__TypesOfArguments__U28main_ContextA_U20main_ContextB_U20Swift_Int32_U20Swift_StringU29202D_U20Swift_Void__(block: kotlin.native.internal.NativePtr): Boolean {
    val __block = run {
        val closurePtr = block;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: ContextA, arg1: ContextB, arg2: Int, arg3: kotlin.String ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _arg1 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg1)
            val _arg2 = arg2
            val _arg3 = arg3.objcPtr()
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__(closureBox.objcPtr(), _arg0, _arg1, _arg2, _arg3)
            run<Unit> { _result }
        }
    }
    plainBlockA(__block)
    return true
}

@ExportedBridge("__root___plainBlockB")
public fun __root___plainBlockB(): kotlin.native.internal.NativePtr {
    val _result = plainBlockB()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___plainBlockC__TypesOfArguments__U28main_Context_U20Swift_StringU29202D_U20Swift_Void__")
public fun __root___plainBlockC__TypesOfArguments__U28main_Context_U20Swift_StringU29202D_U20Swift_Void__(block: kotlin.native.internal.NativePtr): Boolean {
    val __block = run {
        val closurePtr = block;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Context, arg1: kotlin.String ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _arg1 = arg1.objcPtr()
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__(closureBox.objcPtr(), _arg0, _arg1)
            run<Unit> { _result }
        }
    }
    plainBlockC(__block)
    return true
}

@ExportedBridge("__root___unnamedContextParametersFunction__TypesOfArgumentsC2__main_Context_main_ContextB__")
public fun __root___unnamedContextParametersFunction__TypesOfArgumentsC2__main_Context_main_ContextB__(ctx: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean {
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val ___1 = kotlin.native.internal.ref.dereferenceExternalRCRef(_1) as ContextB
    context(__ctx, ___1) { unnamedContextParametersFunction() }
    return true
}

@ExportedBridge("__root___unnamedContextParametersProperty_get__TypesOfArgumentsC2__main_ContextA_main_Context__")
public fun __root___unnamedContextParametersProperty_get__TypesOfArgumentsC2__main_ContextA_main_Context__(_0: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr): Int {
    val ___0 = kotlin.native.internal.ref.dereferenceExternalRCRef(_0) as ContextA
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val _result = context(___0, __ctx) { unnamedContextParametersProperty }
    return _result
}

@ExportedBridge("__root___unnamedContextParametersProperty_set__TypesOfArgumentsC2__main_ContextA_main_Context_Swift_Int32__")
public fun __root___unnamedContextParametersProperty_set__TypesOfArgumentsC2__main_ContextA_main_Context_Swift_Int32__(_0: kotlin.native.internal.NativePtr, ctx: kotlin.native.internal.NativePtr, value: Int): Boolean {
    val ___0 = kotlin.native.internal.ref.dereferenceExternalRCRef(_0) as ContextA
    val __ctx = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx) as Context
    val __value = value
    context(___0, __ctx) { unnamedContextParametersProperty = __value }
    return true
}

@ExportedBridge("main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextB_main_ContextA_Swift_String_Swift_Int32__")
public fun main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextB_main_ContextA_Swift_String_Swift_Int32__(pointerToBlock: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr, _2: kotlin.native.internal.NativePtr, _3: kotlin.native.internal.NativePtr, _4: Int): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val ___1 = kotlin.native.internal.ref.dereferenceExternalRCRef(_1) as ContextB
    val ___2 = kotlin.native.internal.ref.dereferenceExternalRCRef(_2) as ContextA
    val ___3 = interpretObjCPointer<kotlin.String>(_3)
    val ___4 = _4
    (__pointerToBlock as Function4<ContextB, ContextA, kotlin.String, Int, Unit>).invoke(___1, ___2, ___3, ___4)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_Int32__")
public fun main_internal_functional_type_caller_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_Int32__(pointerToBlock: kotlin.native.internal.NativePtr, ctx0: kotlin.native.internal.NativePtr, _2: Int): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val __ctx0 = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx0) as Context
    val ___2 = _2
    (__pointerToBlock as Function2<Context, Int, Unit>).invoke(__ctx0, ___2)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextB_main_ContextA_Swift_String_Swift_Int32__")
public fun main_internal_functional_type_caller_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextB_main_ContextA_Swift_String_Swift_Int32__(pointerToBlock: kotlin.native.internal.NativePtr, ctx0: kotlin.native.internal.NativePtr, ctx1: kotlin.native.internal.NativePtr, _3: kotlin.native.internal.NativePtr, _4: Int): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val __ctx0 = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx0) as ContextB
    val __ctx1 = kotlin.native.internal.ref.dereferenceExternalRCRef(ctx1) as ContextA
    val ___3 = interpretObjCPointer<kotlin.String>(_3)
    val ___4 = _4
    (__pointerToBlock as Function4<ContextB, ContextA, kotlin.String, Int, Unit>).invoke(__ctx0, __ctx1, ___3, ___4)
    return true
}

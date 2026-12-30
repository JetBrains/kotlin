@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport

public final class Bar: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___Bar_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Bar_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class Context: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___Context_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Context_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class ContextA: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___ContextA_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ContextA_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class ContextB: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___ContextB_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ContextB_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class Foo: KotlinRuntime.KotlinBase {
    public static var shared: main.Foo {
        get {
            return main.Foo.__createClassWrapper(externalRCRef: __root___Foo_get())
        }
    }
    private override init() {
        fatalError()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func bar(
        _ context: main.Context,
        arg: any KotlinRuntimeSupport._KotlinBridgeable
    ) -> any KotlinRuntimeSupport._KotlinBridgeable {
        let (ctx) = context
        return KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: Foo_bar__TypesOfArgumentsC1__main_Context_anyU20KotlinRuntimeSupport__KotlinBridgeable__(self.__externalRCRef(), ctx.__externalRCRef(), arg.__externalRCRef()))
    }
    public func complexContextFunction(
        _ context: (contextA: main.ContextA, context: main.Context, contextB: main.ContextB),
        _ receiver: Swift.String,
        count: Swift.Int32
    ) -> Swift.Bool {
        let (contextA, context, contextB) = context
        return Foo_complexContextFunction__TypesOfArgumentsEC3__main_ContextA_main_Context_main_ContextB_Swift_String_Swift_Int32__(self.__externalRCRef(), contextA.__externalRCRef(), context.__externalRCRef(), contextB.__externalRCRef(), receiver, count)
    }
    public func foo(
        _ context: main.Context
    ) -> Swift.Void {
        let (ctx) = context
        return { Foo_foo__TypesOfArgumentsC1__main_Context__(self.__externalRCRef(), ctx.__externalRCRef()); return () }()
    }
    public func getBaz(
        _ context: main.Context
    ) -> any KotlinRuntimeSupport._KotlinBridgeable {
        let (ctx) = context
        return KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: Foo_baz_get__TypesOfArgumentsC1__main_Context__(self.__externalRCRef(), ctx.__externalRCRef()))
    }
    public func getComplexContextProperty(
        _ context: (contextB: main.ContextB, contextA: main.ContextA),
        _ receiver: Swift.String
    ) -> Swift.Int32 {
        let (contextB, contextA) = context
        return Foo_complexContextProperty_get__TypesOfArgumentsEC2__main_ContextB_main_ContextA_Swift_String__(self.__externalRCRef(), contextB.__externalRCRef(), contextA.__externalRCRef(), receiver)
    }
    public func getUnnamedContextParametersProperty(
        _ context: (ctx: main.ContextA, main.Context)
    ) -> Swift.String {
        let (ctx, _1) = context
        return Foo_unnamedContextParametersProperty_get__TypesOfArgumentsC2__main_ContextA_main_Context__(self.__externalRCRef(), ctx.__externalRCRef(), _1.__externalRCRef())
    }
    public func setComplexContextProperty(
        _ context: (contextB: main.ContextB, contextA: main.ContextA),
        _ receiver: Swift.String,
        value: Swift.Int32
    ) -> Swift.Void {
        let (contextB, contextA) = context
        return { Foo_complexContextProperty_set__TypesOfArgumentsEC2__main_ContextB_main_ContextA_Swift_String_Swift_Int32__(self.__externalRCRef(), contextB.__externalRCRef(), contextA.__externalRCRef(), receiver, value); return () }()
    }
    public func setUnnamedContextParametersProperty(
        _ context: (ctx: main.ContextA, main.Context),
        value: Swift.String
    ) -> Swift.Void {
        let (ctx, _1) = context
        return { Foo_unnamedContextParametersProperty_set__TypesOfArgumentsC2__main_ContextA_main_Context_Swift_String__(self.__externalRCRef(), ctx.__externalRCRef(), _1.__externalRCRef(), value); return () }()
    }
    public func unnamedContextParametersFunction(
        _ context: (main.Context, ctx: main.ContextB)
    ) -> Swift.Void {
        let (_0, ctx) = context
        return { Foo_unnamedContextParametersFunction__TypesOfArgumentsC2__main_Context_main_ContextB__(self.__externalRCRef(), _0.__externalRCRef(), ctx.__externalRCRef()); return () }()
    }
}
public func bar(
    _ context: main.Context,
    arg: any KotlinRuntimeSupport._KotlinBridgeable
) -> any KotlinRuntimeSupport._KotlinBridgeable {
    let (ctx) = context
    return KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: __root___bar__TypesOfArgumentsC1__main_Context_anyU20KotlinRuntimeSupport__KotlinBridgeable__(ctx.__externalRCRef(), arg.__externalRCRef()))
}
public func combine(
    _ context: main.Bar,
    bar2: main.Bar
) -> main.Bar {
    let (bar) = context
    return main.Bar.__createClassWrapper(externalRCRef: __root___combine__TypesOfArgumentsC1__main_Bar_main_Bar__(bar.__externalRCRef(), bar2.__externalRCRef()))
}
public func combine(
    _ receiver: main.Bar,
    bar: main.Bar
) -> main.Bar {
    return main.Bar.__createClassWrapper(externalRCRef: __root___combine__TypesOfArgumentsE__main_Bar_main_Bar__(receiver.__externalRCRef(), bar.__externalRCRef()))
}
public func combine(
    bar: main.Bar,
    bar2: main.Bar
) -> main.Bar {
    return main.Bar.__createClassWrapper(externalRCRef: __root___combine__TypesOfArguments__main_Bar_main_Bar__(bar.__externalRCRef(), bar2.__externalRCRef()))
}
public func complexContextFunction(
    _ context: (context: main.Context, contextA: main.ContextA, contextB: main.ContextB),
    _ receiver: Swift.String,
    yes: Swift.Bool
) -> Swift.Int32 {
    let (context, contextA, contextB) = context
    return __root___complexContextFunction__TypesOfArgumentsEC3__main_Context_main_ContextA_main_ContextB_Swift_String_Swift_Bool__(context.__externalRCRef(), contextA.__externalRCRef(), contextB.__externalRCRef(), receiver, yes)
}
public func contextBlockA(
    block: @escaping ((main.ContextA, main.ContextB), Swift.Int32, Swift.String) -> Swift.Void
) -> Swift.Void {
    return { __root___contextBlockA__TypesOfArguments__U2828main_ContextA_U20main_ContextBU29_U20Swift_Int32_U20Swift_StringU29202D_U20Swift_Void__(Unmanaged.passRetained((block as ((main.ContextA, main.ContextB), Swift.Int32, Swift.String) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func contextBlockB() -> ((main.ContextB, main.ContextA), Swift.String, Swift.Int32) -> Swift.Void {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___contextBlockB(), options: .asBestFittingWrapper)
        return { context, _3, _4 in let (ctx0, ctx1) = context;return { main_internal_functional_type_caller_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextB_main_ContextA_Swift_String_Swift_Int32__(pointerToBlock.__externalRCRef(), ctx0.__externalRCRef(), ctx1.__externalRCRef(), _3, _4); return () }() }
    }()
}
public func contextBlockC(
    block: @escaping (main.Context, Swift.String) -> Swift.Void
) -> Swift.Void {
    return { __root___contextBlockC__TypesOfArguments__U28main_Context_U20Swift_StringU29202D_U20Swift_Void__(Unmanaged.passRetained((block as (main.Context, Swift.String) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func contextBlockD() -> (main.Context, Swift.Int32) -> Swift.Void {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___contextBlockD(), options: .asBestFittingWrapper)
        return { context, _2 in let (ctx0) = context;return { main_internal_functional_type_caller_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_Int32__(pointerToBlock.__externalRCRef(), ctx0.__externalRCRef(), _2); return () }() }
    }()
}
public func foo(
    _ context: main.Context
) -> Swift.Void {
    let (ctx) = context
    return { __root___foo__TypesOfArgumentsC1__main_Context__(ctx.__externalRCRef()); return () }()
}
public func getBaz(
    _ context: main.Context
) -> any KotlinRuntimeSupport._KotlinBridgeable {
    let (ctx) = context
    return KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: __root___baz_get__TypesOfArgumentsC1__main_Context__(ctx.__externalRCRef()))
}
public func getComplexContextProperty(
    _ context: (contextA: main.ContextA, contextB: main.ContextB),
    _ receiver: Swift.String
) -> Swift.Bool {
    let (contextA, contextB) = context
    return __root___complexContextProperty_get__TypesOfArgumentsEC2__main_ContextA_main_ContextB_Swift_String__(contextA.__externalRCRef(), contextB.__externalRCRef(), receiver)
}
public func getUnnamedContextParametersProperty(
    _ context: (main.ContextA, ctx: main.Context)
) -> Swift.Int32 {
    let (_0, ctx) = context
    return __root___unnamedContextParametersProperty_get__TypesOfArgumentsC2__main_ContextA_main_Context__(_0.__externalRCRef(), ctx.__externalRCRef())
}
public func plainBlockA(
    block: @escaping (main.ContextA, main.ContextB, Swift.Int32, Swift.String) -> Swift.Void
) -> Swift.Void {
    return { __root___plainBlockA__TypesOfArguments__U28main_ContextA_U20main_ContextB_U20Swift_Int32_U20Swift_StringU29202D_U20Swift_Void__(Unmanaged.passRetained((block as (main.ContextA, main.ContextB, Swift.Int32, Swift.String) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func plainBlockB() -> (main.ContextB, main.ContextA, Swift.String, Swift.Int32) -> Swift.Void {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___plainBlockB(), options: .asBestFittingWrapper)
        return { _1, _2, _3, _4 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextB_main_ContextA_Swift_String_Swift_Int32__(pointerToBlock.__externalRCRef(), _1.__externalRCRef(), _2.__externalRCRef(), _3, _4); return () }() }
    }()
}
public func plainBlockC(
    block: @escaping (main.Context, Swift.String) -> Swift.Void
) -> Swift.Void {
    return { __root___plainBlockC__TypesOfArguments__U28main_Context_U20Swift_StringU29202D_U20Swift_Void__(Unmanaged.passRetained((block as (main.Context, Swift.String) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func setComplexContextProperty(
    _ context: (contextA: main.ContextA, contextB: main.ContextB),
    _ receiver: Swift.String,
    value: Swift.Bool
) -> Swift.Void {
    let (contextA, contextB) = context
    return { __root___complexContextProperty_set__TypesOfArgumentsEC2__main_ContextA_main_ContextB_Swift_String_Swift_Bool__(contextA.__externalRCRef(), contextB.__externalRCRef(), receiver, value); return () }()
}
public func setUnnamedContextParametersProperty(
    _ context: (main.ContextA, ctx: main.Context),
    value: Swift.Int32
) -> Swift.Void {
    let (_0, ctx) = context
    return { __root___unnamedContextParametersProperty_set__TypesOfArgumentsC2__main_ContextA_main_Context_Swift_Int32__(_0.__externalRCRef(), ctx.__externalRCRef(), value); return () }()
}
public func unnamedContextParametersFunction(
    _ context: (ctx: main.Context, main.ContextB)
) -> Swift.Void {
    let (ctx, _1) = context
    return { __root___unnamedContextParametersFunction__TypesOfArgumentsC2__main_Context_main_ContextB__(ctx.__externalRCRef(), _1.__externalRCRef()); return () }()
}
extension main.Bar {
    public func combine(
        bar: main.Bar
    ) -> main.Bar {
        let receiver = self
        return main.combine(receiver, bar: bar)
    }
}
extension Swift.String {
    public func getComplexContextProperty(
        _ context: (contextA: main.ContextA, contextB: main.ContextB)
    ) -> Swift.Bool {
        let receiver = self
        return main.getComplexContextProperty(context, receiver)
    }
}
extension Swift.String {
    public func setComplexContextProperty(
        _ context: (contextA: main.ContextA, contextB: main.ContextB),
        value: Swift.Bool
    ) -> Swift.Void {
        let receiver = self
        return main.setComplexContextProperty(context, receiver, value: value)
    }
}
extension Swift.String {
    public func complexContextFunction(
        _ context: (context: main.Context, contextA: main.ContextA, contextB: main.ContextB),
        yes: Swift.Bool
    ) -> Swift.Int32 {
        let receiver = self
        return main.complexContextFunction(context, receiver, yes: yes)
    }
}
@_cdecl("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__")
package func main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer, _ _2: Swift.UnsafeMutableRawPointer, _ _3: Swift.Int32, _ _4: Swift.String) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (main.ContextA, main.ContextB, Swift.Int32, Swift.String) -> Swift.Void)(main.ContextA.__createClassWrapper(externalRCRef: _1), main.ContextB.__createClassWrapper(externalRCRef: _2), _3, _4)
    return { _result; return true }()
}

@_cdecl("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__")
package func main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer, _ _2: Swift.String) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (main.Context, Swift.String) -> Swift.Void)(main.Context.__createClassWrapper(externalRCRef: _1), _2)
    return { _result; return true }()
}

@_cdecl("main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__")
package func main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Context_Swift_String__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ ctx0: Swift.UnsafeMutableRawPointer, _ _2: Swift.String) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (main.Context, Swift.String) -> Swift.Void)((main.Context.__createClassWrapper(externalRCRef: ctx0)), _2)
    return { _result; return true }()
}

@_cdecl("main_internal_functional_type_callee_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__")
package func main_internal_functional_type_callee_context2_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_ContextA_main_ContextB_Swift_Int32_Swift_String__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ ctx0: Swift.UnsafeMutableRawPointer, _ ctx1: Swift.UnsafeMutableRawPointer, _ _3: Swift.Int32, _ _4: Swift.String) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! ((main.ContextA, main.ContextB), Swift.Int32, Swift.String) -> Swift.Void)((main.ContextA.__createClassWrapper(externalRCRef: ctx0), main.ContextB.__createClassWrapper(externalRCRef: ctx1)), _3, _4)
    return { _result; return true }()
}

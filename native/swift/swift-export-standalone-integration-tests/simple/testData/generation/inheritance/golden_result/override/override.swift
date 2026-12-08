@_implementationOnly import KotlinBridges_override
import KotlinRuntime
import KotlinRuntimeSupport

public protocol P: KotlinRuntime.KotlinBase, override._P {
    func f() -> Swift.Void
}
@objc(_override_P)
public protocol _P {
}
public protocol __P: KotlinRuntimeSupport._KotlinBridgeable {
}
open class Base: KotlinRuntime.KotlinBase {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == override.Base.self {
             __kt = __root___Base_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Base_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func g(
        x: any override.P
    ) -> Swift.Void {
        if Self.self == override.Base.self || Self.__kotlinIsDynamicWrapper {
            return { Base_g__TypesOfArguments__anyU20override_P__(self.__externalRCRef(), x.__externalRCRef()); return () }()
        } else {
            return { Base_g__TypesOfArguments__anyU20override_P___direct(self.__externalRCRef(), x.__externalRCRef()); return () }()
        }
    }
}
open class Sub: override.Base {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == override.Sub.self {
             __kt = __root___Sub_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Sub_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open override func g(
        x: any override.P
    ) -> Swift.Void {
        if Self.self == override.Sub.self || Self.__kotlinIsDynamicWrapper {
            return { Sub_g__TypesOfArguments__anyU20override_P__(self.__externalRCRef(), x.__externalRCRef()); return () }()
        } else {
            return { Sub_g__TypesOfArguments__anyU20override_P___direct(self.__externalRCRef(), x.__externalRCRef()); return () }()
        }
    }
}
@_documentation(visibility: internal)
extension override.P where Self : override.__P {
    public func f() -> Swift.Void {
        return { P_f(self.__externalRCRef()); return () }()
    }
}
extension override.P {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: override.P, override.__P where Wrapped : override._P {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: override._P {
}
@_cdecl("Base_g__TypesOfArguments__anyU20override_P____reverse_swift")
package func Base_g__TypesOfArguments__anyU20override_P____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ x: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = override.Base.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.g(x: KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: x, conformsTo: override.P.Type.self) as! any override.P)
    return { _result; return true }()
}

@_cdecl("P_f__reverse_swift")
package func P_f__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: override.P.Type.self) as! any override.P
    let _result: Swift.Void = _self.f()
    return { _result; return true }()
}

@_cdecl("Sub_g__TypesOfArguments__anyU20override_P____reverse_swift")
package func Sub_g__TypesOfArguments__anyU20override_P____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ x: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = override.Sub.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.g(x: KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: x, conformsTo: override.P.Type.self) as! any override.P)
    return { _result; return true }()
}

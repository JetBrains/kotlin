@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport

public protocol ThrowingInterface: KotlinRuntime.KotlinBase, main._ThrowingInterface {
    func bar() throws -> Swift.String
}
@objc(_main_ThrowingInterface)
public protocol _ThrowingInterface {
}
public protocol __ThrowingInterface: KotlinRuntimeSupport._KotlinBridgeable {
}
open class Base: KotlinRuntime.KotlinBase {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == main.Base.self {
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
    open func foo() throws -> Swift.String {
        if Self.self == main.Base.self || Self.__kotlinIsDynamicWrapper {
            var _out_error: UnsafeMutableRawPointer? = nil
            let _result = Base_foo(self.__externalRCRef(), &_out_error)
            try KotlinRuntimeSupport.raiseKotlinError(_out_error)
            return _result
        } else {
            var _out_error: UnsafeMutableRawPointer? = nil
            let _result = Base_foo_direct(self.__externalRCRef(), &_out_error)
            try KotlinRuntimeSupport.raiseKotlinError(_out_error)
            return _result
        }
    }
}
public final class FinalKotlinSubclass: main.Base {
    public override init() {
        let __kt = __root___FinalKotlinSubclass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___FinalKotlinSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public override func foo() throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = FinalKotlinSubclass_foo(self.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
}
public final class GrandSubclass: main.KotlinSubclass {
    public override init() {
        let __kt = __root___GrandSubclass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___GrandSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public override func foo() throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = GrandSubclass_foo(self.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
}
public final class InterfaceImpl: KotlinRuntime.KotlinBase, main.ThrowingInterface, main.__ThrowingInterface {
    public override init() {
        let __kt = __root___InterfaceImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___InterfaceImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func bar() throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = InterfaceImpl_bar(self.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
}
open class KotlinSubclass: main.Base {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == main.KotlinSubclass.self {
             __kt = __root___KotlinSubclass_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___KotlinSubclass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open override func foo() throws -> Swift.String {
        if Self.self == main.KotlinSubclass.self || Self.__kotlinIsDynamicWrapper {
            var _out_error: UnsafeMutableRawPointer? = nil
            let _result = KotlinSubclass_foo(self.__externalRCRef(), &_out_error)
            try KotlinRuntimeSupport.raiseKotlinError(_out_error)
            return _result
        } else {
            var _out_error: UnsafeMutableRawPointer? = nil
            let _result = KotlinSubclass_foo_direct(self.__externalRCRef(), &_out_error)
            try KotlinRuntimeSupport.raiseKotlinError(_out_error)
            return _result
        }
    }
}
@_documentation(visibility: internal)
extension main.ThrowingInterface where Self : main.__ThrowingInterface {
    public func bar() throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingInterface_bar(self.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
}
extension main.ThrowingInterface {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.ThrowingInterface, main.__ThrowingInterface where Wrapped : main._ThrowingInterface {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._ThrowingInterface {
}
@_cdecl("Base_foo__reverse_swift")
package func Base_foo__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ _out_error: Swift.UnsafeMutablePointer<Swift.UnsafeMutableRawPointer?>) -> Swift.String {
    let _self = main.Base.__createClassWrapper(externalRCRef: `self`)
    do {
        let _result: Swift.String = try _self.foo()
        return _result
    } catch {
        _out_error.pointee = KotlinRuntimeSupport.kotlinThrowableRCRef(for: error)
        return ""
    }
}

@_cdecl("KotlinSubclass_foo__reverse_swift")
package func KotlinSubclass_foo__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ _out_error: Swift.UnsafeMutablePointer<Swift.UnsafeMutableRawPointer?>) -> Swift.String {
    let _self = main.KotlinSubclass.__createClassWrapper(externalRCRef: `self`)
    do {
        let _result: Swift.String = try _self.foo()
        return _result
    } catch {
        _out_error.pointee = KotlinRuntimeSupport.kotlinThrowableRCRef(for: error)
        return ""
    }
}

@_cdecl("ThrowingInterface_bar__reverse_swift")
package func ThrowingInterface_bar__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ _out_error: Swift.UnsafeMutablePointer<Swift.UnsafeMutableRawPointer?>) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.ThrowingInterface.Type.self) as! any main.ThrowingInterface
    do {
        let _result: Swift.String = try _self.bar()
        return _result
    } catch {
        _out_error.pointee = KotlinRuntimeSupport.kotlinThrowableRCRef(for: error)
        return ""
    }
}

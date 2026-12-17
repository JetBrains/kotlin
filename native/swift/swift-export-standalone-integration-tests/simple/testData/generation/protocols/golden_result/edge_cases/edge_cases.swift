@_exported import ExportedKotlinPackages
@_implementationOnly import KotlinBridges_edge_cases
import KotlinRuntime
import KotlinRuntimeSupport

public protocol Baz: KotlinRuntime.KotlinBase, edge_cases._Baz {
    func foo(
        result: any KotlinRuntimeSupport._KotlinBridgeable
    ) -> Swift.Void
}
public protocol InterfaceA: KotlinRuntime.KotlinBase, edge_cases._InterfaceA {
    func foo() -> Swift.Void
}
public protocol InterfaceB: KotlinRuntime.KotlinBase, edge_cases.InterfaceA, edge_cases._InterfaceB {
    func bar() -> Swift.Void
}
public protocol SomeInterface: KotlinRuntime.KotlinBase, edge_cases._SomeInterface {
    func getSomething(
        _ receiver: Swift.String
    ) -> Swift.Int32
    func getSomethingWithContext(
        _ context: (any edge_cases.Baz, any ExportedKotlinPackages.conflictingTypealiases.Foo),
        _ receiver: Swift.String
    ) -> Swift.Int32
    func `repeat`(
        _ receiver: Swift.String,
        count: Swift.Int32
    ) -> [Swift.String]
    func repeatWithContext(
        _ context: (any edge_cases.Baz, any ExportedKotlinPackages.conflictingTypealiases.Foo),
        _ receiver: Swift.String,
        count: Swift.Int32
    ) -> [Swift.String]
    func setSomething(
        _ receiver: Swift.String,
        value: Swift.Int32
    ) -> Swift.Void
    func setSomethingWithContext(
        _ context: (any edge_cases.Baz, any ExportedKotlinPackages.conflictingTypealiases.Foo),
        _ receiver: Swift.String,
        value: Swift.Int32
    ) -> Swift.Void
}
@objc(_edge_cases_Baz)
public protocol _Baz {
}
@objc(_edge_cases_InterfaceA)
public protocol _InterfaceA {
}
@objc(_edge_cases_InterfaceB)
public protocol _InterfaceB: edge_cases._InterfaceA {
}
@objc(_edge_cases_SomeInterface)
public protocol _SomeInterface {
}
public protocol __Baz: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __InterfaceA: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __InterfaceB: KotlinRuntimeSupport._KotlinBridgeable, edge_cases.__InterfaceA {
}
public protocol __SomeInterface: KotlinRuntimeSupport._KotlinBridgeable {
}
open class ClassC: KotlinRuntime.KotlinBase, edge_cases.InterfaceB, edge_cases.__InterfaceB {
    public override init() {
        precondition(Self.self != edge_cases.ClassC.self, "edge_cases.ClassC is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ClassC_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func bar() -> Swift.Void {
        if Self.self == edge_cases.ClassC.self {
            return { ClassC_bar(self.__externalRCRef()); return () }()
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'edge_cases.ClassC.bar': a Swift subclass must override it and must not call super.")
        }
    }
    public final func baz() -> Swift.Void {
        return { ClassC_baz(self.__externalRCRef()); return () }()
    }
    open func foo() -> Swift.Void {
        if Self.self == edge_cases.ClassC.self {
            return { ClassC_foo(self.__externalRCRef()); return () }()
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'edge_cases.ClassC.foo': a Swift subclass must override it and must not call super.")
        }
    }
}
public final class _ExportedKotlinPackages_conflictingTypealiases_Bar_Conflict: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = conflictingTypealiases_Bar_Conflict_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { conflictingTypealiases_Bar_Conflict_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class _ExportedKotlinPackages_conflictingTypealiases_Foo_Conflict: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = conflictingTypealiases_Foo_Conflict_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { conflictingTypealiases_Foo_Conflict_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.conflictingTypealiases.Bar where Self : ExportedKotlinPackages.conflictingTypealiases.__Bar {
}
extension ExportedKotlinPackages.conflictingTypealiases.Bar {
    public typealias Conflict = edge_cases._ExportedKotlinPackages_conflictingTypealiases_Bar_Conflict
}
@_documentation(visibility: internal)
extension edge_cases.Baz where Self : edge_cases.__Baz {
    public func foo(
        result: any KotlinRuntimeSupport._KotlinBridgeable
    ) -> Swift.Void {
        return { Baz_foo__TypesOfArguments__anyU20KotlinRuntimeSupport__KotlinBridgeable__(self.__externalRCRef(), result.__externalRCRef()); return () }()
    }
}
extension edge_cases.Baz {
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.conflictingTypealiases.Foo where Self : ExportedKotlinPackages.conflictingTypealiases.__Foo {
}
extension ExportedKotlinPackages.conflictingTypealiases.Foo {
    public typealias Conflict = edge_cases._ExportedKotlinPackages_conflictingTypealiases_Foo_Conflict
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.Foo where Self : ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.__Foo {
}
extension ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.Foo {
}
@_documentation(visibility: internal)
extension edge_cases.InterfaceA where Self : edge_cases.__InterfaceA {
    public func foo() -> Swift.Void {
        return { InterfaceA_foo(self.__externalRCRef()); return () }()
    }
}
extension edge_cases.InterfaceA {
}
@_documentation(visibility: internal)
extension edge_cases.InterfaceB where Self : edge_cases.__InterfaceB {
    public func bar() -> Swift.Void {
        return { InterfaceB_bar(self.__externalRCRef()); return () }()
    }
    public func foo() -> Swift.Void {
        return { InterfaceA_foo(self.__externalRCRef()); return () }()
    }
}
extension edge_cases.InterfaceB {
}
@_documentation(visibility: internal)
extension edge_cases.SomeInterface where Self : edge_cases.__SomeInterface {
    public func getSomething(
        _ receiver: Swift.String
    ) -> Swift.Int32 {
        return SomeInterface_something_get__TypesOfArgumentsE__Swift_String__(self.__externalRCRef(), receiver)
    }
    public func getSomethingWithContext(
        _ context: (any edge_cases.Baz, any ExportedKotlinPackages.conflictingTypealiases.Foo),
        _ receiver: Swift.String
    ) -> Swift.Int32 {
        let (_0, _1) = context
        return SomeInterface_somethingWithContext_get__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String__(self.__externalRCRef(), _0.__externalRCRef(), _1.__externalRCRef(), receiver)
    }
    public func `repeat`(
        _ receiver: Swift.String,
        count: Swift.Int32
    ) -> [Swift.String] {
        return SomeInterface_repeat__TypesOfArgumentsE__Swift_String_Swift_Int32__(self.__externalRCRef(), receiver, count) as! Swift.Array<Swift.String>
    }
    public func repeatWithContext(
        _ context: (any edge_cases.Baz, any ExportedKotlinPackages.conflictingTypealiases.Foo),
        _ receiver: Swift.String,
        count: Swift.Int32
    ) -> [Swift.String] {
        let (_0, _1) = context
        return SomeInterface_repeatWithContext__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String_Swift_Int32__(self.__externalRCRef(), _0.__externalRCRef(), _1.__externalRCRef(), receiver, count) as! Swift.Array<Swift.String>
    }
    public func setSomething(
        _ receiver: Swift.String,
        value: Swift.Int32
    ) -> Swift.Void {
        return { SomeInterface_something_set__TypesOfArgumentsE__Swift_String_Swift_Int32__(self.__externalRCRef(), receiver, value); return () }()
    }
    public func setSomethingWithContext(
        _ context: (any edge_cases.Baz, any ExportedKotlinPackages.conflictingTypealiases.Foo),
        _ receiver: Swift.String,
        value: Swift.Int32
    ) -> Swift.Void {
        let (_0, _1) = context
        return { SomeInterface_somethingWithContext_set__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String_Swift_Int32__(self.__externalRCRef(), _0.__externalRCRef(), _1.__externalRCRef(), receiver, value); return () }()
    }
}
extension edge_cases.SomeInterface {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: edge_cases.SomeInterface, edge_cases.__SomeInterface where Wrapped : edge_cases._SomeInterface {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: edge_cases.InterfaceA, edge_cases.__InterfaceA where Wrapped : edge_cases._InterfaceA {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: edge_cases.InterfaceB, edge_cases.__InterfaceB where Wrapped : edge_cases._InterfaceB {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: edge_cases.Baz, edge_cases.__Baz where Wrapped : edge_cases._Baz {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.conflictingTypealiases.Foo, ExportedKotlinPackages.conflictingTypealiases.__Foo where Wrapped : ExportedKotlinPackages.conflictingTypealiases._Foo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.conflictingTypealiases.Bar, ExportedKotlinPackages.conflictingTypealiases.__Bar where Wrapped : ExportedKotlinPackages.conflictingTypealiases._Bar {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.Foo, ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.__Foo where Wrapped : ExportedKotlinPackages.org.jetbrains.kotlin.`internal`._Foo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.u2764_️s_u20_Kotlin, ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.___u2764_️s_u20_Kotlin where Wrapped : ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.__u2764_️s_u20_Kotlin {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: edge_cases._SomeInterface {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: edge_cases._InterfaceA {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: edge_cases._InterfaceB {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: edge_cases._Baz {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.conflictingTypealiases._Foo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.conflictingTypealiases._Bar {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.jetbrains.kotlin.`internal`._Foo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.__u2764_️s_u20_Kotlin {
}
extension ExportedKotlinPackages.conflictingTypealiases {
    public protocol Bar: KotlinRuntime.KotlinBase, ExportedKotlinPackages.conflictingTypealiases.Foo, ExportedKotlinPackages.conflictingTypealiases._Bar {
    }
    public protocol Foo: KotlinRuntime.KotlinBase, ExportedKotlinPackages.conflictingTypealiases._Foo {
    }
    @objc(_ExportedKotlinPackages_conflictingTypealiases_Bar)
    public protocol _Bar: ExportedKotlinPackages.conflictingTypealiases._Foo {
    }
    @objc(_ExportedKotlinPackages_conflictingTypealiases_Foo)
    public protocol _Foo {
    }
    public protocol __Bar: KotlinRuntimeSupport._KotlinBridgeable, ExportedKotlinPackages.conflictingTypealiases.__Foo {
    }
    public protocol __Foo: KotlinRuntimeSupport._KotlinBridgeable {
    }
}
extension ExportedKotlinPackages.org.jetbrains.kotlin.`internal` {
    public protocol Foo: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.jetbrains.kotlin.`internal`._Foo {
    }
    @objc(_ExportedKotlinPackages_org_jetbrains_kotlin_internal_Foo)
    public protocol _Foo {
    }
    public protocol __Foo: KotlinRuntimeSupport._KotlinBridgeable {
    }
    public protocol ___u2764_️s_u20_Kotlin: KotlinRuntimeSupport._KotlinBridgeable {
    }
    @objc(_ExportedKotlinPackages_org_jetbrains_kotlin_internal_u2764_️s_u20_Kotlin)
    public protocol __u2764_️s_u20_Kotlin {
    }
    public protocol u2764_️s_u20_Kotlin: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.__u2764_️s_u20_Kotlin {
    }
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.u2764_️s_u20_Kotlin where Self : ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.___u2764_️s_u20_Kotlin {
}
extension ExportedKotlinPackages.org.jetbrains.kotlin.`internal`.u2764_️s_u20_Kotlin {
}
@_cdecl("Baz_foo__TypesOfArguments__anyU20KotlinRuntimeSupport__KotlinBridgeable____reverse_swift")
package func Baz_foo__TypesOfArguments__anyU20KotlinRuntimeSupport__KotlinBridgeable____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ result: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.Baz.Type.self) as! any edge_cases.Baz
    let _result: Swift.Void = _self.foo(result: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: result))
    return { _result; return true }()
}

@_cdecl("ClassC_bar__reverse_swift")
package func ClassC_bar__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = edge_cases.ClassC.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.bar()
    return { _result; return true }()
}

@_cdecl("ClassC_foo__reverse_swift")
package func ClassC_foo__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = edge_cases.ClassC.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.foo()
    return { _result; return true }()
}

@_cdecl("InterfaceA_foo__reverse_swift")
package func InterfaceA_foo__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.InterfaceA.Type.self) as! any edge_cases.InterfaceA
    let _result: Swift.Void = _self.foo()
    return { _result; return true }()
}

@_cdecl("InterfaceB_bar__reverse_swift")
package func InterfaceB_bar__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.InterfaceB.Type.self) as! any edge_cases.InterfaceB
    let _result: Swift.Void = _self.bar()
    return { _result; return true }()
}

@_cdecl("SomeInterface_repeatWithContext__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String_Swift_Int32____reverse_swift")
package func SomeInterface_repeatWithContext__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String_Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ _0: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer, _ receiver: Swift.String, _ count: Swift.Int32) -> Any {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.SomeInterface.Type.self) as! any edge_cases.SomeInterface
    let _result: Swift.Array<Swift.String> = _self.repeatWithContext((KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: _0, conformsTo: edge_cases.Baz.Type.self) as! any edge_cases.Baz, KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: _1, conformsTo: ExportedKotlinPackages.conflictingTypealiases.Foo.Type.self) as! any ExportedKotlinPackages.conflictingTypealiases.Foo), receiver, count: count)
    return _result
}

@_cdecl("SomeInterface_repeat__TypesOfArgumentsE__Swift_String_Swift_Int32____reverse_swift")
package func SomeInterface_repeat__TypesOfArgumentsE__Swift_String_Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ receiver: Swift.String, _ count: Swift.Int32) -> Any {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.SomeInterface.Type.self) as! any edge_cases.SomeInterface
    let _result: Swift.Array<Swift.String> = _self.`repeat`(receiver, count: count)
    return _result
}

@_cdecl("SomeInterface_somethingWithContext_get__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String____reverse_swift")
package func SomeInterface_somethingWithContext_get__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ _0: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer, _ receiver: Swift.String) -> Swift.Int32 {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.SomeInterface.Type.self) as! any edge_cases.SomeInterface
    let _result: Swift.Int32 = _self.getSomethingWithContext((KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: _0, conformsTo: edge_cases.Baz.Type.self) as! any edge_cases.Baz, KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: _1, conformsTo: ExportedKotlinPackages.conflictingTypealiases.Foo.Type.self) as! any ExportedKotlinPackages.conflictingTypealiases.Foo), receiver)
    return _result
}

@_cdecl("SomeInterface_somethingWithContext_set__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String_Swift_Int32____reverse_swift")
package func SomeInterface_somethingWithContext_set__TypesOfArgumentsEC2__anyU20edge_cases_Baz_anyU20ExportedKotlinPackages_conflictingTypealiases_Foo_Swift_String_Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ _0: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer, _ receiver: Swift.String, _ value: Swift.Int32) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.SomeInterface.Type.self) as! any edge_cases.SomeInterface
    let _result: Swift.Void = _self.setSomethingWithContext((KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: _0, conformsTo: edge_cases.Baz.Type.self) as! any edge_cases.Baz, KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: _1, conformsTo: ExportedKotlinPackages.conflictingTypealiases.Foo.Type.self) as! any ExportedKotlinPackages.conflictingTypealiases.Foo), receiver, value: value)
    return { _result; return true }()
}

@_cdecl("SomeInterface_something_get__TypesOfArgumentsE__Swift_String____reverse_swift")
package func SomeInterface_something_get__TypesOfArgumentsE__Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ receiver: Swift.String) -> Swift.Int32 {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.SomeInterface.Type.self) as! any edge_cases.SomeInterface
    let _result: Swift.Int32 = _self.getSomething(receiver)
    return _result
}

@_cdecl("SomeInterface_something_set__TypesOfArgumentsE__Swift_String_Swift_Int32____reverse_swift")
package func SomeInterface_something_set__TypesOfArgumentsE__Swift_String_Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ receiver: Swift.String, _ value: Swift.Int32) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: edge_cases.SomeInterface.Type.self) as! any edge_cases.SomeInterface
    let _result: Swift.Void = _self.setSomething(receiver, value: value)
    return { _result; return true }()
}

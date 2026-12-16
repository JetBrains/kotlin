@_exported import ExportedKotlinPackages
@_implementationOnly import KotlinBridges_lib
import KotlinRuntime
import KotlinRuntimeSupport

@_spi(ExperimentalLibApi)
public typealias ExperimentalClassList = [lib.ExperimentalLibClass]
@_spi(InternalLibApi)
public typealias InternalLibAlias = Swift.String
@_spi(InterfaceOptInOne)
public protocol InterfaceOne: KotlinRuntime.KotlinBase, lib._InterfaceOne {
}
@_spi(InterfaceOptInTwo)
public protocol InterfaceTwo: KotlinRuntime.KotlinBase, lib._InterfaceTwo {
}
@_spi(InternalLibApi)
public protocol InternalLibInterface: KotlinRuntime.KotlinBase, lib._InternalLibInterface {
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    var experimentalProp: Swift.String {
        @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
        get
        @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
        set
    }
    @_spi(InternalLibApi)
    var foo: Swift.String {
        @_spi(InternalLibApi)
        get
        @_spi(InternalLibApi)
        set
    }
    @_spi(InternalLibApi)
    var internalProp: Swift.String {
        @_spi(InternalLibApi)
        get
        @_spi(InternalLibApi)
        set
    }
    @_spi(InternalLibApi)
    func bar() -> Swift.Void
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    func experimentalFun() -> Swift.Void
    @_spi(InternalLibApi)
    func internalFun() -> Swift.Void
}
@objc(_lib_InterfaceOne)
public protocol _InterfaceOne {
}
@objc(_lib_InterfaceTwo)
public protocol _InterfaceTwo {
}
@objc(_lib_InternalLibInterface)
public protocol _InternalLibInterface {
}
@_spi(InterfaceOptInOne)
public protocol __InterfaceOne: KotlinRuntimeSupport._KotlinBridgeable {
}
@_spi(InterfaceOptInTwo)
public protocol __InterfaceTwo: KotlinRuntimeSupport._KotlinBridgeable {
}
@_spi(InternalLibApi)
public protocol __InternalLibInterface: KotlinRuntimeSupport._KotlinBridgeable {
}
@_spi(ExperimentalLibApi)
public final class ExperimentalLibClass: KotlinRuntime.KotlinBase {
    @_spi(ExperimentalLibApi)
    public var foo: Swift.String {
        @_spi(ExperimentalLibApi)
        get {
            return ExperimentalLibClass_foo_get(self.__externalRCRef())
        }
        @_spi(ExperimentalLibApi)
        set {
            return { ExperimentalLibClass_foo_set__TypesOfArguments__Swift_String__(self.__externalRCRef(), newValue); return () }()
        }
    }
    @_spi(ExperimentalLibApi)
    public override init() {
        let __kt = __root___ExperimentalLibClass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ExperimentalLibClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    @_spi(ExperimentalLibApi)
    public init(
        x: Swift.Int32
    ) {
        let __kt = __root___ExperimentalLibClass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ExperimentalLibClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, x); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    @_spi(ExperimentalLibApi)
    public func bar() -> Swift.Void {
        return { ExperimentalLibClass_bar(self.__externalRCRef()); return () }()
    }
}
@_spi(OpenClassOptIn)
open class OpenClass: KotlinRuntime.KotlinBase {
    @_spi(OpenClassOptIn)
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == lib.OpenClass.self {
             __kt = __root___OpenClass_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___OpenClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
open class OverrideBase: KotlinRuntime.KotlinBase {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == lib.OverrideBase.self {
             __kt = __root___OverrideBase_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___OverrideBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func bar() -> Swift.String {
        if Self.self == lib.OverrideBase.self || Self.__kotlinIsDynamicWrapper {
            return OverrideBase_bar(self.__externalRCRef())
        } else {
            return OverrideBase_bar_direct(self.__externalRCRef())
        }
    }
    @_spi(ExperimentalLibApi)
    open func foo() -> Swift.String {
        if Self.self == lib.OverrideBase.self || Self.__kotlinIsDynamicWrapper {
            return OverrideBase_foo(self.__externalRCRef())
        } else {
            return OverrideBase_foo_direct(self.__externalRCRef())
        }
    }
}
open class OverrideDerived: lib.OverrideBase {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == lib.OverrideDerived.self {
             __kt = __root___OverrideDerived_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___OverrideDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    @_spi(ExperimentalLibApi)
    open override func bar() -> Swift.String {
        if Self.self == lib.OverrideDerived.self || Self.__kotlinIsDynamicWrapper {
            return OverrideDerived_bar(self.__externalRCRef())
        } else {
            return OverrideDerived_bar_direct(self.__externalRCRef())
        }
    }
    @_spi(ExperimentalLibApi)
    open override func foo() -> Swift.String {
        if Self.self == lib.OverrideDerived.self || Self.__kotlinIsDynamicWrapper {
            return OverrideDerived_foo(self.__externalRCRef())
        } else {
            return OverrideDerived_foo_direct(self.__externalRCRef())
        }
    }
}
public final class RegularLibClass: KotlinRuntime.KotlinBase {
    @_spi(ExperimentalLibApi)
    public final class MarkedNested: KotlinRuntime.KotlinBase {
        @_spi(ExperimentalLibApi)
        public override init() {
            let __kt = RegularLibClass_MarkedNested_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { RegularLibClass_MarkedNested_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @_spi(ExperimentalLibApi)
        public func member() -> Swift.String {
            return RegularLibClass_MarkedNested_member(self.__externalRCRef())
        }
    }
    public override init() {
        let __kt = __root___RegularLibClass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___RegularLibClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    @_spi(InternalLibApi)
    public init(
        a: Swift.String
    ) {
        let __kt = __root___RegularLibClass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___RegularLibClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_String__(__kt, a); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
@_spi(ExperimentalLibApi)
open class SpiAbstractClass: KotlinRuntime.KotlinBase {
    @_spi(ExperimentalLibApi)
    public override init() {
        precondition(Self.self != lib.SpiAbstractClass.self, "lib.SpiAbstractClass is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___SpiAbstractClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    @_spi(ExperimentalLibApi)
    open func implementMe() -> Swift.String {
        if Self.self == lib.SpiAbstractClass.self || Self.__kotlinIsDynamicWrapper {
            return SpiAbstractClass_implementMe(self.__externalRCRef())
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'lib.SpiAbstractClass.implementMe': a Swift subclass must override it and must not call super.")
        }
    }
    @_spi(ExperimentalLibApi)
    public final func template() -> Swift.String {
        return SpiAbstractClass_template(self.__externalRCRef())
    }
}
public var experimentalLibSetter: Swift.String {
    get {
        return __root___experimentalLibSetter_get()
    }
    @_spi(ExperimentalLibApi)
    set {
        return { __root___experimentalLibSetter_set__TypesOfArguments__Swift_String__(newValue); return () }()
    }
}
@_spi(ExperimentalLibApi)
public var experimentalProperty: Swift.String {
    @_spi(ExperimentalLibApi)
    get {
        return __root___experimentalProperty_get()
    }
    @_spi(ExperimentalLibApi)
    set {
        return { __root___experimentalProperty_set__TypesOfArguments__Swift_String__(newValue); return () }()
    }
}
@_spi(InternalLibApi)
public var fooA: any lib.InternalLibInterface {
    @_spi(InternalLibApi)
    get {
        return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___fooA_get(), conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    }
}
@_spi(ExperimentalLibApi)
public var fooB: lib.ExperimentalLibClass {
    @_spi(ExperimentalLibApi)
    get {
        return lib.ExperimentalLibClass.__createClassWrapper(externalRCRef: __root___fooB_get())
    }
}
public var internalLibSetter: Swift.String {
    get {
        return __root___internalLibSetter_get()
    }
    @_spi(InternalLibApi)
    set {
        return { __root___internalLibSetter_set__TypesOfArguments__Swift_String__(newValue); return () }()
    }
}
@_spi(InternalLibApi)
public var internalProperty: Swift.String {
    @_spi(InternalLibApi)
    get {
        return __root___internalProperty_get()
    }
    @_spi(InternalLibApi)
    set {
        return { __root___internalProperty_set__TypesOfArguments__Swift_String__(newValue); return () }()
    }
}
@_spi(ExperimentalLibApi)
public func experimentalLibFunction() -> Swift.Void {
    return { __root___experimentalLibFunction(); return () }()
}
@_spi(ExperimentalLibApi) @_spi(InternalLibApi)
public func fooA(
    _ context: any lib.InternalLibInterface,
    b: lib.ExperimentalLibClass
) -> Swift.Void {
    let (a) = context
    return { __root___fooA__TypesOfArgumentsC1__anyU20lib_InternalLibInterface_lib_ExperimentalLibClass__(a.__externalRCRef(), b.__externalRCRef()); return () }()
}
@_spi(ExperimentalLibApi) @_spi(InternalLibApi)
public func fooB(
    _ receiver: any lib.InternalLibInterface
) -> lib.ExperimentalLibClass {
    return lib.ExperimentalLibClass.__createClassWrapper(externalRCRef: __root___fooB__TypesOfArgumentsE__anyU20lib_InternalLibInterface__(receiver.__externalRCRef()))
}
@_spi(InternalLibApi)
public func fooC() -> any lib.InternalLibInterface {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___fooC(), conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
}
@_spi(ExperimentalLibApi)
public func fooD() -> lib.ExperimentalLibClass {
    return lib.ExperimentalLibClass.__createClassWrapper(externalRCRef: __root___fooD())
}
@_spi(InternalLibApi)
public func genericFunction(
    a: any lib.InternalLibInterface
) -> Swift.String {
    return __root___genericFunction__TypesOfArguments__anyU20lib_InternalLibInterface__(a.__externalRCRef())
}
@_spi(InternalLibApi)
public func getGenericProperty(
    _ receiver: any lib.InternalLibInterface
) -> Swift.String {
    return __root___genericProperty_get__TypesOfArgumentsE__anyU20lib_InternalLibInterface__(receiver.__externalRCRef())
}
@_spi(InternalLibApi)
public func internalLibFunction() -> Swift.Void {
    return { __root___internalLibFunction(); return () }()
}
@_spi(ExperimentalLibApi)
public func mapOfSpi() -> [Swift.String: lib.ExperimentalLibClass] {
    return __root___mapOfSpi() as! Swift.Dictionary<Swift.String,lib.ExperimentalLibClass>
}
public func normalLibFunction() -> Swift.Void {
    return { __root___normalLibFunction(); return () }()
}
@_spi(InternalLibApi)
public func returnAlias() -> lib.InternalLibAlias {
    return __root___returnAlias()
}
@_spi(ExperimentalLibApi)
public func returnsGenericAlias() -> lib.ExperimentalClassList {
    return __root___returnsGenericAlias() as! Swift.Array<lib.ExperimentalLibClass>
}
@_documentation(visibility: internal)
extension lib.InterfaceOne where Self : lib.__InterfaceOne {
}
extension lib.InterfaceOne {
}
@_documentation(visibility: internal)
extension lib.InterfaceTwo where Self : lib.__InterfaceTwo {
}
extension lib.InterfaceTwo {
}
extension lib.InternalLibInterface {
    @_spi(InternalLibApi)
    public var genericProperty: Swift.String {
        @_spi(InternalLibApi)
        get {
            let receiver = self
            return lib.getGenericProperty(receiver)
        }
    }
}
extension lib.InternalLibInterface {
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    public func fooB() -> lib.ExperimentalLibClass {
        let receiver = self
        return lib.fooB(receiver)
    }
}
@_documentation(visibility: internal)
extension lib.InternalLibInterface where Self : lib.__InternalLibInterface {
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    public var experimentalProp: Swift.String {
        @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
        get {
            return InternalLibInterface_experimentalProp_get(self.__externalRCRef())
        }
        @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
        set {
            return { InternalLibInterface_experimentalProp_set__TypesOfArguments__Swift_String__(self.__externalRCRef(), newValue); return () }()
        }
    }
    @_spi(InternalLibApi)
    public var foo: Swift.String {
        @_spi(InternalLibApi)
        get {
            return InternalLibInterface_foo_get(self.__externalRCRef())
        }
        @_spi(InternalLibApi)
        set {
            return { InternalLibInterface_foo_set__TypesOfArguments__Swift_String__(self.__externalRCRef(), newValue); return () }()
        }
    }
    @_spi(InternalLibApi)
    public var internalProp: Swift.String {
        @_spi(InternalLibApi)
        get {
            return InternalLibInterface_internalProp_get(self.__externalRCRef())
        }
        @_spi(InternalLibApi)
        set {
            return { InternalLibInterface_internalProp_set__TypesOfArguments__Swift_String__(self.__externalRCRef(), newValue); return () }()
        }
    }
    @_spi(InternalLibApi)
    public func bar() -> Swift.Void {
        return { InternalLibInterface_bar(self.__externalRCRef()); return () }()
    }
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    public func experimentalFun() -> Swift.Void {
        return { InternalLibInterface_experimentalFun(self.__externalRCRef()); return () }()
    }
    @_spi(InternalLibApi)
    public func internalFun() -> Swift.Void {
        return { InternalLibInterface_internalFun(self.__externalRCRef()); return () }()
    }
}
extension lib.InternalLibInterface {
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    public var experimentalProp: Swift.String {
        @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
        get {
            fatalError("'experimentalProp' is an @_spi requirement that must be implemented by Swift conformers")
        }
        @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
        set {
            fatalError("'experimentalProp' is an @_spi requirement that must be implemented by Swift conformers")
        }
    }
    @_spi(ExperimentalLibApi) @_spi(InternalLibApi)
    public func experimentalFun() -> Swift.Void {
        fatalError("'experimentalFun' is an @_spi requirement that must be implemented by Swift conformers")
    }
}
@_spi(InternalLibApi) @_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: lib.InternalLibInterface, lib.__InternalLibInterface where Wrapped : lib._InternalLibInterface {
}
@_spi(InterfaceOptInOne) @_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: lib.InterfaceOne, lib.__InterfaceOne where Wrapped : lib._InterfaceOne {
}
@_spi(InterfaceOptInTwo) @_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: lib.InterfaceTwo, lib.__InterfaceTwo where Wrapped : lib._InterfaceTwo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: lib._InternalLibInterface {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: lib._InterfaceOne {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: lib._InterfaceTwo {
}
extension ExportedKotlinPackages.spi.first {
    @_spi(spi$first$OptInMarker)
    public static func firstGroupFunction() -> Swift.Void {
        return { spi_first_firstGroupFunction(); return () }()
    }
}
extension ExportedKotlinPackages.spi.second {
    @_spi(spi$second$OptInMarker)
    public static func secondGroupFunction() -> Swift.Void {
        return { spi_second_secondGroupFunction(); return () }()
    }
}
@_cdecl("InternalLibInterface_bar__reverse_swift")
package func InternalLibInterface_bar__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.Void = _self.bar()
    return { _result; return true }()
}

@_cdecl("InternalLibInterface_experimentalFun__reverse_swift")
package func InternalLibInterface_experimentalFun__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.Void = _self.experimentalFun()
    return { _result; return true }()
}

@_cdecl("InternalLibInterface_experimentalProp_get__reverse_swift")
package func InternalLibInterface_experimentalProp_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.String = _self.experimentalProp
    return _result
}

@_cdecl("InternalLibInterface_experimentalProp_set__TypesOfArguments__Swift_String____reverse_swift")
package func InternalLibInterface_experimentalProp_set__TypesOfArguments__Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.String) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.Void = { _self.experimentalProp = newValue }()
    return { _result; return true }()
}

@_cdecl("InternalLibInterface_foo_get__reverse_swift")
package func InternalLibInterface_foo_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.String = _self.foo
    return _result
}

@_cdecl("InternalLibInterface_foo_set__TypesOfArguments__Swift_String____reverse_swift")
package func InternalLibInterface_foo_set__TypesOfArguments__Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.String) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.Void = { _self.foo = newValue }()
    return { _result; return true }()
}

@_cdecl("InternalLibInterface_internalFun__reverse_swift")
package func InternalLibInterface_internalFun__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.Void = _self.internalFun()
    return { _result; return true }()
}

@_cdecl("InternalLibInterface_internalProp_get__reverse_swift")
package func InternalLibInterface_internalProp_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.String = _self.internalProp
    return _result
}

@_cdecl("InternalLibInterface_internalProp_set__TypesOfArguments__Swift_String____reverse_swift")
package func InternalLibInterface_internalProp_set__TypesOfArguments__Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.String) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: lib.InternalLibInterface.Type.self) as! any lib.InternalLibInterface
    let _result: Swift.Void = { _self.internalProp = newValue }()
    return { _result; return true }()
}

@_cdecl("OverrideBase_bar__reverse_swift")
package func OverrideBase_bar__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = lib.OverrideBase.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self.bar()
    return _result
}

@_cdecl("OverrideBase_foo__reverse_swift")
package func OverrideBase_foo__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = lib.OverrideBase.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self.foo()
    return _result
}

@_cdecl("OverrideDerived_bar__reverse_swift")
package func OverrideDerived_bar__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = lib.OverrideDerived.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self.bar()
    return _result
}

@_cdecl("OverrideDerived_foo__reverse_swift")
package func OverrideDerived_foo__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = lib.OverrideDerived.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self.foo()
    return _result
}

@_cdecl("SpiAbstractClass_implementMe__reverse_swift")
package func SpiAbstractClass_implementMe__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = lib.SpiAbstractClass.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self.implementMe()
    return _result
}


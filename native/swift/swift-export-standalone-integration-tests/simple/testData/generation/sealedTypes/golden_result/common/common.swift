@_exported import ExportedKotlinPackages
@_implementationOnly import KotlinBridges_common
import KotlinRuntime
import KotlinRuntimeSupport

public enum _ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child_SealedType: KotlinRuntimeSupport.SealedType {
    case x(common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child.X_SealedType)
    public var value: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child {
        get {
            switch self {
            case let .x(type): type.value
            }
        }
    }
}
public enum _ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child_SealedType: KotlinRuntimeSupport.SealedType {
    case y(common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child.Y_SealedType)
    public var value: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child {
        get {
            switch self {
            case let .y(type): type.value
            }
        }
    }
}
public typealias ClassC = ExportedKotlinPackages.org.kotlin.foo.ClassC
public typealias ClassC_SealedType = ExportedKotlinPackages.org.kotlin.foo.ClassC_SealedType
public typealias ClassD = ExportedKotlinPackages.org.kotlin.foo.ClassD
public typealias ClassD_SealedType = ExportedKotlinPackages.org.kotlin.foo.ClassD_SealedType
public typealias ClassE = ExportedKotlinPackages.org.kotlin.foo.ClassE
public typealias ClassE_SealedType = ExportedKotlinPackages.org.kotlin.foo.ClassE_SealedType
@available(*, unavailable, message: "unavailable")
public typealias DeprecatedErrorSubClass = ExportedKotlinPackages.org.kotlin.foo.DeprecatedErrorSubClass
@available(*, unavailable, message: "unavailable")
public typealias DeprecatedErrorSubClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.DeprecatedErrorSubClass_SealedType
@available(*, deprecated, message: "deprecated")
public typealias DeprecatedWarningSubClass = ExportedKotlinPackages.org.kotlin.foo.DeprecatedWarningSubClass
@available(*, deprecated, message: "deprecated")
public typealias DeprecatedWarningSubClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.DeprecatedWarningSubClass_SealedType
public typealias EnumClassA = ExportedKotlinPackages.org.kotlin.foo.EnumClassA
public typealias EnumClassB = ExportedKotlinPackages.org.kotlin.foo.EnumClassB
public typealias ExportedContainedInheritor = ExportedKotlinPackages.org.kotlin.foo.ExportedContainedInheritor
public typealias ExportedContainedInheritor_SealedType = ExportedKotlinPackages.org.kotlin.foo.ExportedContainedInheritor_SealedType
public typealias InterfaceC = ExportedKotlinPackages.org.kotlin.foo.InterfaceC
public typealias InterfaceC_SealedType = ExportedKotlinPackages.org.kotlin.foo.InterfaceC_SealedType
public typealias InterfaceWithNestedSealedA = ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedA
public typealias InterfaceWithNestedSealedB = ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedB
public typealias MyClassA = ExportedKotlinPackages.org.kotlin.foo.MyClassA
public typealias MyClassB = ExportedKotlinPackages.org.kotlin.foo.MyClassB
public typealias MySealedClass = ExportedKotlinPackages.org.kotlin.foo.MySealedClass
public typealias MySealedClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.MySealedClass_SealedType
@available(*, unavailable, message: "Unavailable type(s): ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError")
public typealias NonDeprecatedSubClassA = ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassA
@available(*, unavailable, message: "Unavailable type(s): ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError")
public typealias NonDeprecatedSubClassA_SealedType = ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassA_SealedType
public typealias NonDeprecatedSubClassB = ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassB
public typealias NonDeprecatedSubClassB_SealedType = ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassB_SealedType
public typealias NonSealedNonOptInClassA = ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassA
public typealias NonSealedNonOptInClassA_SealedType = ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassA_SealedType
@_spi(org$kotlin$foo$OptInA)
public typealias NonSealedNonOptInClassB = ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassB
@_spi(org$kotlin$foo$OptInA)
public typealias NonSealedNonOptInClassB_SealedType = ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassB_SealedType
@_spi(org$kotlin$foo$OptInA) @_spi(org$kotlin$foo$OptInB)
public typealias NonSealedOptInClass = ExportedKotlinPackages.org.kotlin.foo.NonSealedOptInClass
@_spi(org$kotlin$foo$OptInA) @_spi(org$kotlin$foo$OptInB)
public typealias NonSealedOptInClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.NonSealedOptInClass_SealedType
public typealias QueryResult = ExportedKotlinPackages.org.kotlin.foo.QueryResult
public typealias QueryResult_SealedType = ExportedKotlinPackages.org.kotlin.foo.QueryResult_SealedType
public typealias RenamedSealedClass = ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass
public typealias RenamedSealedClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass_SealedType
public typealias SealedClassA = ExportedKotlinPackages.org.kotlin.foo.SealedClassA
public typealias SealedClassA_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedClassA_SealedType
public typealias SealedClassB = ExportedKotlinPackages.org.kotlin.foo.SealedClassB
public typealias SealedClassB_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedClassB_SealedType
@available(*, unavailable, message: "unavailable")
public typealias SealedClassDeprecatedError = ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError
@available(*, unavailable, message: "unavailable")
public typealias SealedClassDeprecatedError_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError_SealedType
@available(*, deprecated, message: "deprecated")
public typealias SealedClassDeprecatedWarning = ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedWarning
@available(*, deprecated, message: "deprecated")
public typealias SealedClassDeprecatedWarning_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedWarning_SealedType
public typealias SealedClassNonDeprecated = ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated
public typealias SealedClassNonDeprecated_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated_SealedType
public typealias SealedInterfaceA = ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA
public typealias SealedInterfaceA_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType
public typealias SealedInterfaceB = ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB
public typealias SealedInterfaceB_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB_SealedType
public typealias SealedInterfaceWithContainedInheritor = ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor
public typealias SealedInterfaceWithContainedInheritor_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor_SealedType
public typealias SealedNonOptInClass = ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass
public typealias SealedNonOptInClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass_SealedType
@_spi(org$kotlin$foo$OptInA)
public typealias SealedOptInClass = ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass
@_spi(org$kotlin$foo$OptInA)
public typealias SealedOptInClass_SealedType = ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass_SealedType
public typealias _InterfaceC = ExportedKotlinPackages.org.kotlin.foo._InterfaceC
public typealias _InterfaceWithNestedSealedA = ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedA
public typealias _InterfaceWithNestedSealedB = ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedB
public typealias _QueryResult = ExportedKotlinPackages.org.kotlin.foo._QueryResult
public typealias _SealedInterfaceA = ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceA
public typealias _SealedInterfaceB = ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceB
public typealias _SealedInterfaceWithContainedInheritor = ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceWithContainedInheritor
public typealias __InterfaceC = ExportedKotlinPackages.org.kotlin.foo.__InterfaceC
public typealias __InterfaceWithNestedSealedA = ExportedKotlinPackages.org.kotlin.foo.__InterfaceWithNestedSealedA
public typealias __InterfaceWithNestedSealedB = ExportedKotlinPackages.org.kotlin.foo.__InterfaceWithNestedSealedB
public typealias __QueryResult = ExportedKotlinPackages.org.kotlin.foo.__QueryResult
public typealias __SealedInterfaceA = ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA
public typealias __SealedInterfaceB = ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceB
public typealias __SealedInterfaceWithContainedInheritor = ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceWithContainedInheritor
open class _ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child: KotlinRuntime.KotlinBase {
    public final class X: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child {
        public static var shared: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child.X {
            get {
                return common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child.X.__createClassWrapper(externalRCRef: org_kotlin_foo_InterfaceWithNestedSealedA_Child_X_get())
            }
        }
        private init() {
            fatalError()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child_SealedType {
            .x(.init(self))
        }
    }
    public struct X_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child.X
        init(
            _ value: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child.X
        ) {
            self.value = value
        }
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func sealedType() -> common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child_SealedType {
        switch self {
        case let value as common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child.X: .x(.init(value))
        default: fatalError("missing sealedType for \(self)")
        }
    }
}
open class _ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child: KotlinRuntime.KotlinBase {
    public final class Y: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child {
        public static var shared: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child.Y {
            get {
                return common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child.Y.__createClassWrapper(externalRCRef: org_kotlin_foo_InterfaceWithNestedSealedB_Child_Y_get())
            }
        }
        private init() {
            fatalError()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child_SealedType {
            .y(.init(self))
        }
    }
    public struct Y_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child.Y
        init(
            _ value: common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child.Y
        ) {
            self.value = value
        }
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func sealedType() -> common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child_SealedType {
        switch self {
        case let value as common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child.Y: .y(.init(value))
        default: fatalError("missing sealedType for \(self)")
        }
    }
}
public final class _ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.QueryResult, ExportedKotlinPackages.org.kotlin.foo.__QueryResult {
    public var value: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch org_kotlin_foo_QueryResult_AsyncValue_value_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
    public init(
        value: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) {
        let __kt = org_kotlin_foo_QueryResult_AsyncValue_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { org_kotlin_foo_QueryResult_AsyncValue_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt, value.map { it in it.__externalRCRef() } ?? nil); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.QueryResult_SealedType {
        .asyncValue(.init(self))
    }
}
public final class _ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.QueryResult, ExportedKotlinPackages.org.kotlin.foo.__QueryResult {
    public var value: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch org_kotlin_foo_QueryResult_Value_value_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
    public init(
        value: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) {
        let __kt = org_kotlin_foo_QueryResult_Value_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { org_kotlin_foo_QueryResult_Value_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt, value.map { it in it.__externalRCRef() } ?? nil); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.QueryResult_SealedType {
        .value(.init(self))
    }
}
public struct _ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue_SealedType: KotlinRuntimeSupport.SealedType {
    public let value: common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue
    init(
        _ value: common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue
    ) {
        self.value = value
    }
}
public struct _ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value_SealedType: KotlinRuntimeSupport.SealedType {
    public let value: common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value
    init(
        _ value: common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value
    ) {
        self.value = value
    }
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.InterfaceC where Self : ExportedKotlinPackages.org.kotlin.foo.__InterfaceC {
}
extension ExportedKotlinPackages.org.kotlin.foo.InterfaceC {
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType {
        .interfaceC(.init(self))
    }
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedA where Self : ExportedKotlinPackages.org.kotlin.foo.__InterfaceWithNestedSealedA {
}
extension ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedA {
    public typealias Child = common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child
    public typealias Child_SealedType = common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA_Child_SealedType
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedB where Self : ExportedKotlinPackages.org.kotlin.foo.__InterfaceWithNestedSealedB {
}
extension ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedB {
    public typealias Child = common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child
    public typealias Child_SealedType = common._ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB_Child_SealedType
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.QueryResult where Self : ExportedKotlinPackages.org.kotlin.foo.__QueryResult {
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.QueryResult_SealedType {
        switch self {
        case let value as common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue: .asyncValue(.init(value))
        case let value as common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value: .value(.init(value))
        default: fatalError("missing sealedType for \(self)")
        }
    }
}
extension ExportedKotlinPackages.org.kotlin.foo.QueryResult {
    public typealias AsyncValue = common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue
    public typealias AsyncValue_SealedType = common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue_SealedType
    public typealias Value = common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value
    public typealias Value_SealedType = common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value_SealedType
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA where Self : ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA {
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType {
        switch self {
        case let value as ExportedKotlinPackages.org.kotlin.foo.ClassE: .classE(.init(value))
        case let value as ExportedKotlinPackages.org.kotlin.foo.InterfaceC: .interfaceC(.init(value))
        case let value as ExportedKotlinPackages.org.kotlin.foo.SealedClassA: .sealedClassA(value.sealedType())
        case let value as ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB: .sealedInterfaceB(.init(value))
        default: .unknown(.init(self))
        }
    }
}
extension ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA {
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB where Self : ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceB {
}
extension ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB {
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType {
        .sealedInterfaceB(.init(self))
    }
}
@_documentation(visibility: internal)
extension ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor where Self : ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceWithContainedInheritor {
    public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor_SealedType {
        switch self {
        case let value as ExportedKotlinPackages.org.kotlin.foo.ExportedContainedInheritor: .exportedContainedInheritor(.init(value))
        default: .unknown(.init(self))
        }
    }
}
extension ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.QueryResult, ExportedKotlinPackages.org.kotlin.foo.__QueryResult where Wrapped : ExportedKotlinPackages.org.kotlin.foo._QueryResult {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceWithContainedInheritor where Wrapped : ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceWithContainedInheritor {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA where Wrapped : ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceA {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceB where Wrapped : ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceB {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.InterfaceC, ExportedKotlinPackages.org.kotlin.foo.__InterfaceC where Wrapped : ExportedKotlinPackages.org.kotlin.foo._InterfaceC {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedA, ExportedKotlinPackages.org.kotlin.foo.__InterfaceWithNestedSealedA where Wrapped : ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedA {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.org.kotlin.foo.InterfaceWithNestedSealedB, ExportedKotlinPackages.org.kotlin.foo.__InterfaceWithNestedSealedB where Wrapped : ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedB {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._QueryResult {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceWithContainedInheritor {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceA {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceB {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._InterfaceC {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedA {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedB {
}
extension ExportedKotlinPackages.org.kotlin.foo {
    public enum EnumClassA: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
        case ONE
        case TWO
        case THREE
        public var description: Swift.String {
            get {
                switch self {
                case .ONE: "ONE"
                case .TWO: "TWO"
                case .THREE: "THREE"
                default: fatalError()
                }
            }
        }
        public var rawValue: Swift.Int32 {
            get {
                switch self {
                case .ONE: 0
                case .TWO: 1
                case .THREE: 2
                default: fatalError()
                }
            }
        }
        public init?(
            _ description: Swift.String
        ) {
            switch description {
            case "ONE": self = .ONE
            case "TWO": self = .TWO
            case "THREE": self = .THREE
            default: return nil
            }
        }
        public init?(
            rawValue: Swift.Int32
        ) {
            guard 0..<3 ~= rawValue else { return nil }
            self = EnumClassA.allCases[Int(rawValue)]
        }
        public init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            switch org_kotlin_foo_EnumClassA_ordinal(__externalRCRefUnsafe) {
            case 0: self = .ONE
            case 1: self = .TWO
            case 2: self = .THREE
            default: fatalError()
            }
        }
        public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
            return switch self {
            case .ONE: org_kotlin_foo_EnumClassA_ONE()
            case .TWO: org_kotlin_foo_EnumClassA_TWO()
            case .THREE: org_kotlin_foo_EnumClassA_THREE()
            default: fatalError()
            }
        }
    }
    public enum EnumClassB: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
        case FOUR
        case FIVE
        case SIX
        public var description: Swift.String {
            get {
                switch self {
                case .FOUR: "FOUR"
                case .FIVE: "FIVE"
                case .SIX: "SIX"
                default: fatalError()
                }
            }
        }
        public var rawValue: Swift.Int32 {
            get {
                switch self {
                case .FOUR: 0
                case .FIVE: 1
                case .SIX: 2
                default: fatalError()
                }
            }
        }
        public init?(
            _ description: Swift.String
        ) {
            switch description {
            case "FOUR": self = .FOUR
            case "FIVE": self = .FIVE
            case "SIX": self = .SIX
            default: return nil
            }
        }
        public init?(
            rawValue: Swift.Int32
        ) {
            guard 0..<3 ~= rawValue else { return nil }
            self = EnumClassB.allCases[Int(rawValue)]
        }
        public init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            switch org_kotlin_foo_EnumClassB_ordinal(__externalRCRefUnsafe) {
            case 0: self = .FOUR
            case 1: self = .FIVE
            case 2: self = .SIX
            default: fatalError()
            }
        }
        public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
            return switch self {
            case .FOUR: org_kotlin_foo_EnumClassB_FOUR()
            case .FIVE: org_kotlin_foo_EnumClassB_FIVE()
            case .SIX: org_kotlin_foo_EnumClassB_SIX()
            default: fatalError()
            }
        }
    }
    public enum MySealedClass_SealedType: KotlinRuntimeSupport.SealedType {
        case myClassAInner(ExportedKotlinPackages.org.kotlin.foo.MyClassA.Inner_SealedType)
        case myClassBInner(ExportedKotlinPackages.org.kotlin.foo.MyClassB.Inner_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.MySealedClass {
            get {
                switch self {
                case let .myClassAInner(type): type.value
                case let .myClassBInner(type): type.value
                }
            }
        }
    }
    public enum QueryResult_SealedType: KotlinRuntimeSupport.SealedType {
        case asyncValue(common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_AsyncValue_SealedType)
        case value(common._ExportedKotlinPackages_org_kotlin_foo_QueryResult_Value_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.QueryResult {
            get {
                switch self {
                case let .asyncValue(type): type.value
                case let .value(type): type.value
                }
            }
        }
    }
    public enum RenamedSealedClass_SealedType: KotlinRuntimeSupport.SealedType {
        case inheritor(ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass.Inheritor_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass {
            get {
                switch self {
                case let .inheritor(type): type.value
                }
            }
        }
    }
    public enum SealedClassA_SealedType: KotlinRuntimeSupport.SealedType {
        case classC(ExportedKotlinPackages.org.kotlin.foo.ClassC_SealedType)
        case sealedClassB(ExportedKotlinPackages.org.kotlin.foo.SealedClassB_SealedType)
        case unknown(ExportedKotlinPackages.org.kotlin.foo.SealedClassA_SealedType.Unknown)
        public struct Unknown: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.SealedClassA
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.SealedClassA
            ) {
                self.value = value
            }
        }
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedClassA {
            get {
                switch self {
                case let .classC(type): type.value
                case let .sealedClassB(type): type.value
                case let .unknown(type): type.value
                }
            }
        }
    }
    public enum SealedClassB_SealedType: KotlinRuntimeSupport.SealedType {
        case classD(ExportedKotlinPackages.org.kotlin.foo.ClassD_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedClassB {
            get {
                switch self {
                case let .classD(type): type.value
                }
            }
        }
    }
    @available(*, unavailable, message: "unavailable")
    public enum SealedClassDeprecatedError_SealedType: KotlinRuntimeSupport.SealedType {
        case unknown(ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError_SealedType.Unknown)
        @available(*, unavailable, message: "unavailable")
        public struct Unknown: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError
            ) {
                self.value = value
            }
        }
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError {
            get {
                switch self {
                case let .unknown(type): type.value
                }
            }
        }
    }
    @available(*, deprecated, message: "deprecated")
    public enum SealedClassDeprecatedWarning_SealedType: KotlinRuntimeSupport.SealedType {
        case nonDeprecatedSubClassB(ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassB_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedWarning {
            get {
                switch self {
                case let .nonDeprecatedSubClassB(type): type.value
                }
            }
        }
    }
    public enum SealedClassNonDeprecated_SealedType: KotlinRuntimeSupport.SealedType {
        @available(*, deprecated, message: "deprecated")
        case deprecatedWarningSubClass(ExportedKotlinPackages.org.kotlin.foo.DeprecatedWarningSubClass_SealedType)
        case unknown(ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated_SealedType.Unknown)
        public struct Unknown: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated
            ) {
                self.value = value
            }
        }
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated {
            get {
                switch self {
                case let .deprecatedWarningSubClass(type): type.value
                case let .unknown(type): type.value
                }
            }
        }
    }
    public enum SealedInterfaceA_SealedType: KotlinRuntimeSupport.SealedType {
        case classE(ExportedKotlinPackages.org.kotlin.foo.ClassE_SealedType)
        case interfaceC(ExportedKotlinPackages.org.kotlin.foo.InterfaceC_SealedType)
        case sealedClassA(ExportedKotlinPackages.org.kotlin.foo.SealedClassA_SealedType)
        case sealedInterfaceB(ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB_SealedType)
        case unknown(ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType.Unknown)
        public struct Unknown: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA
            ) {
                self.value = value
            }
        }
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA {
            get {
                switch self {
                case let .classE(type): type.value
                case let .interfaceC(type): type.value
                case let .sealedClassA(type): type.value
                case let .sealedInterfaceB(type): type.value
                case let .unknown(type): type.value
                }
            }
        }
    }
    public enum SealedInterfaceWithContainedInheritor_SealedType: KotlinRuntimeSupport.SealedType {
        case exportedContainedInheritor(ExportedKotlinPackages.org.kotlin.foo.ExportedContainedInheritor_SealedType)
        case unknown(ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor_SealedType.Unknown)
        public struct Unknown: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor
            ) {
                self.value = value
            }
        }
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor {
            get {
                switch self {
                case let .exportedContainedInheritor(type): type.value
                case let .unknown(type): type.value
                }
            }
        }
    }
    public enum SealedNonOptInClass_SealedType: KotlinRuntimeSupport.SealedType {
        case nonSealedNonOptInClassA(ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassA_SealedType)
        @_spi(org$kotlin$foo$OptInA)
        case sealedOptInClass(ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass {
            get {
                switch self {
                case let .nonSealedNonOptInClassA(type): type.value
                case let .sealedOptInClass(type): type.value
                }
            }
        }
    }
    @_spi(org$kotlin$foo$OptInA)
    public enum SealedOptInClass_SealedType: KotlinRuntimeSupport.SealedType {
        @_spi(org$kotlin$foo$OptInA)
        case nonSealedNonOptInClassB(ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassB_SealedType)
        @_spi(org$kotlin$foo$OptInA) @_spi(org$kotlin$foo$OptInB)
        case nonSealedOptInClass(ExportedKotlinPackages.org.kotlin.foo.NonSealedOptInClass_SealedType)
        public var value: ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass {
            get {
                switch self {
                case let .nonSealedNonOptInClassB(type): type.value
                case let .nonSealedOptInClass(type): type.value
                }
            }
        }
    }
    public protocol InterfaceC: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA, ExportedKotlinPackages.org.kotlin.foo._InterfaceC {
        func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType
    }
    public protocol InterfaceWithNestedSealedA: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedA {
    }
    public protocol InterfaceWithNestedSealedB: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo._InterfaceWithNestedSealedB {
    }
    public protocol QueryResult: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo._QueryResult {
        func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.QueryResult_SealedType
    }
    public protocol SealedInterfaceA: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceA {
        func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType
    }
    public protocol SealedInterfaceB: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA, ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceB {
        func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType
    }
    public protocol SealedInterfaceWithContainedInheritor: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceWithContainedInheritor {
        func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor_SealedType
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_InterfaceC)
    public protocol _InterfaceC: ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceA {
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedA)
    public protocol _InterfaceWithNestedSealedA {
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_InterfaceWithNestedSealedB)
    public protocol _InterfaceWithNestedSealedB {
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_QueryResult)
    public protocol _QueryResult {
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_SealedInterfaceA)
    public protocol _SealedInterfaceA {
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_SealedInterfaceB)
    public protocol _SealedInterfaceB: ExportedKotlinPackages.org.kotlin.foo._SealedInterfaceA {
    }
    @objc(_ExportedKotlinPackages_org_kotlin_foo_SealedInterfaceWithContainedInheritor)
    public protocol _SealedInterfaceWithContainedInheritor {
    }
    public protocol __InterfaceC: KotlinRuntimeSupport._KotlinBridgeable, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA {
    }
    public protocol __InterfaceWithNestedSealedA: KotlinRuntimeSupport._KotlinBridgeable {
    }
    public protocol __InterfaceWithNestedSealedB: KotlinRuntimeSupport._KotlinBridgeable {
    }
    public protocol __QueryResult: KotlinRuntimeSupport._KotlinBridgeable {
    }
    public protocol __SealedInterfaceA: KotlinRuntimeSupport._KotlinBridgeable {
    }
    public protocol __SealedInterfaceB: KotlinRuntimeSupport._KotlinBridgeable, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA {
    }
    public protocol __SealedInterfaceWithContainedInheritor: KotlinRuntimeSupport._KotlinBridgeable {
    }
    public final class ClassC: ExportedKotlinPackages.org.kotlin.foo.SealedClassA {
        public init() {
            let __kt = org_kotlin_foo_ClassC_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_ClassC_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassA_SealedType {
            .classC(.init(self))
        }
    }
    public final class ClassD: ExportedKotlinPackages.org.kotlin.foo.SealedClassB {
        public init() {
            let __kt = org_kotlin_foo_ClassD_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_ClassD_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassB_SealedType {
            .classD(.init(self))
        }
    }
    public final class ClassE: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA {
        public override init() {
            let __kt = org_kotlin_foo_ClassE_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_ClassE_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType {
            .classE(.init(self))
        }
    }
    @available(*, unavailable, message: "unavailable")
    public final class DeprecatedErrorSubClass: ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated {
        public init() {
            let __kt = org_kotlin_foo_DeprecatedErrorSubClass_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_DeprecatedErrorSubClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated_SealedType {
            .unknown(.init(self))
        }
    }
    @available(*, deprecated, message: "deprecated")
    public final class DeprecatedWarningSubClass: ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated {
        public init() {
            let __kt = org_kotlin_foo_DeprecatedWarningSubClass_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_DeprecatedWarningSubClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated_SealedType {
            .deprecatedWarningSubClass(.init(self))
        }
    }
    public final class ExportedContainedInheritor: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceWithContainedInheritor {
        public override init() {
            let __kt = org_kotlin_foo_ExportedContainedInheritor_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_ExportedContainedInheritor_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceWithContainedInheritor_SealedType {
            .exportedContainedInheritor(.init(self))
        }
    }
    public final class MyClassA: KotlinRuntime.KotlinBase {
        open class Inner: ExportedKotlinPackages.org.kotlin.foo.MySealedClass {
            package override init(
                __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
                options: KotlinRuntime.KotlinBaseConstructionOptions
            ) {
                super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
            }
            public final override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.MySealedClass_SealedType {
                .myClassAInner(.init(self))
            }
        }
        public struct Inner_SealedType: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.MyClassA.Inner
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.MyClassA.Inner
            ) {
                self.value = value
            }
        }
        public override init() {
            let __kt = org_kotlin_foo_MyClassA_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_MyClassA_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
    }
    public final class MyClassB: KotlinRuntime.KotlinBase {
        open class Inner: ExportedKotlinPackages.org.kotlin.foo.MySealedClass {
            package override init(
                __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
                options: KotlinRuntime.KotlinBaseConstructionOptions
            ) {
                super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
            }
            public final override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.MySealedClass_SealedType {
                .myClassBInner(.init(self))
            }
        }
        public struct Inner_SealedType: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.MyClassB.Inner
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.MyClassB.Inner
            ) {
                self.value = value
            }
        }
        public override init() {
            let __kt = org_kotlin_foo_MyClassB_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_MyClassB_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
    }
    open class MySealedClass: KotlinRuntime.KotlinBase {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.MySealedClass_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.MyClassA.Inner: .myClassAInner(.init(value))
            case let value as ExportedKotlinPackages.org.kotlin.foo.MyClassB.Inner: .myClassBInner(.init(value))
            default: fatalError("missing sealedType for \(self)")
            }
        }
    }
    @available(*, unavailable, message: "Unavailable type(s): ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError")
    public final class NonDeprecatedSubClassA: ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError {
        public init() {
            let __kt = org_kotlin_foo_NonDeprecatedSubClassA_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_NonDeprecatedSubClassA_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @available(*, unavailable, message: "unavailable")
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError_SealedType {
            .unknown(.init(self))
        }
    }
    public final class NonDeprecatedSubClassB: ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedWarning {
        public init() {
            let __kt = org_kotlin_foo_NonDeprecatedSubClassB_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_NonDeprecatedSubClassB_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @available(*, deprecated, message: "deprecated")
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedWarning_SealedType {
            .nonDeprecatedSubClassB(.init(self))
        }
    }
    public final class NonSealedNonOptInClassA: ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass {
        public init() {
            let __kt = org_kotlin_foo_NonSealedNonOptInClassA_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_NonSealedNonOptInClassA_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass_SealedType {
            .nonSealedNonOptInClassA(.init(self))
        }
    }
    @_spi(org$kotlin$foo$OptInA)
    public final class NonSealedNonOptInClassB: ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass {
        @_spi(org$kotlin$foo$OptInA)
        public init() {
            let __kt = org_kotlin_foo_NonSealedNonOptInClassB_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_NonSealedNonOptInClassB_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @_spi(org$kotlin$foo$OptInA)
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass_SealedType {
            .nonSealedNonOptInClassB(.init(self))
        }
    }
    @_spi(org$kotlin$foo$OptInA) @_spi(org$kotlin$foo$OptInB)
    public final class NonSealedOptInClass: ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass {
        @_spi(org$kotlin$foo$OptInA) @_spi(org$kotlin$foo$OptInB)
        public init() {
            let __kt = org_kotlin_foo_NonSealedOptInClass_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { org_kotlin_foo_NonSealedOptInClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @_spi(org$kotlin$foo$OptInA)
        public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass_SealedType {
            .nonSealedOptInClass(.init(self))
        }
    }
    open class RenamedSealedClass: KotlinRuntime.KotlinBase {
        public final class Inheritor: ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass {
            public init() {
                let __kt = org_kotlin_foo_ObjCNamedSealedClass_Inheritor_init_allocate()
                super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
                { org_kotlin_foo_ObjCNamedSealedClass_Inheritor_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
            }
            package override init(
                __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
                options: KotlinRuntime.KotlinBaseConstructionOptions
            ) {
                super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
            }
            public override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass_SealedType {
                .inheritor(.init(self))
            }
        }
        public struct Inheritor_SealedType: KotlinRuntimeSupport.SealedType {
            public let value: ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass.Inheritor
            init(
                _ value: ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass.Inheritor
            ) {
                self.value = value
            }
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.RenamedSealedClass.Inheritor: .inheritor(.init(value))
            default: fatalError("missing sealedType for \(self)")
            }
        }
    }
    open class SealedClassA: KotlinRuntime.KotlinBase, ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA, ExportedKotlinPackages.org.kotlin.foo.__SealedInterfaceA {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassA_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.ClassC: .classC(.init(value))
            case let value as ExportedKotlinPackages.org.kotlin.foo.SealedClassB: .sealedClassB(value.sealedType())
            default: .unknown(.init(self))
            }
        }
        @_disfavoredOverload
        public final func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceA_SealedType {
            .sealedClassA(sealedType())
        }
    }
    open class SealedClassB: ExportedKotlinPackages.org.kotlin.foo.SealedClassA {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassB_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.ClassD: .classD(.init(value))
            default: fatalError("missing sealedType for \(self)")
            }
        }
        @_disfavoredOverload
        public final override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassA_SealedType {
            .sealedClassB(sealedType())
        }
    }
    @available(*, unavailable, message: "unavailable")
    open class SealedClassDeprecatedError: KotlinRuntime.KotlinBase {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @available(*, unavailable, message: "unavailable")
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError_SealedType {
            switch self {
            default: .unknown(.init(self))
            }
        }
    }
    @available(*, deprecated, message: "deprecated")
    open class SealedClassDeprecatedWarning: KotlinRuntime.KotlinBase {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @available(*, deprecated, message: "deprecated")
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedWarning_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassB: .nonDeprecatedSubClassB(.init(value))
            default: fatalError("missing sealedType for \(self)")
            }
        }
    }
    open class SealedClassNonDeprecated: KotlinRuntime.KotlinBase {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedClassNonDeprecated_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.DeprecatedWarningSubClass: .deprecatedWarningSubClass(.init(value))
            default: .unknown(.init(self))
            }
        }
    }
    open class SealedNonOptInClass: KotlinRuntime.KotlinBase {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassA: .nonSealedNonOptInClassA(.init(value))
            case let value as ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass: .sealedOptInClass(value.sealedType())
            default: fatalError("missing sealedType for \(self)")
            }
        }
    }
    @_spi(org$kotlin$foo$OptInA)
    open class SealedOptInClass: ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass {
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        @_spi(org$kotlin$foo$OptInA)
        open func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedOptInClass_SealedType {
            switch self {
            case let value as ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassB: .nonSealedNonOptInClassB(.init(value))
            case let value as ExportedKotlinPackages.org.kotlin.foo.NonSealedOptInClass: .nonSealedOptInClass(.init(value))
            default: fatalError("missing sealedType for \(self)")
            }
        }
        @_disfavoredOverload
        public final override func sealedType() -> ExportedKotlinPackages.org.kotlin.foo.SealedNonOptInClass_SealedType {
            .sealedOptInClass(sealedType())
        }
    }
    public struct ClassC_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.ClassC
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.ClassC
        ) {
            self.value = value
        }
    }
    public struct ClassD_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.ClassD
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.ClassD
        ) {
            self.value = value
        }
    }
    public struct ClassE_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.ClassE
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.ClassE
        ) {
            self.value = value
        }
    }
    @available(*, unavailable, message: "unavailable")
    public struct DeprecatedErrorSubClass_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.DeprecatedErrorSubClass
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.DeprecatedErrorSubClass
        ) {
            self.value = value
        }
    }
    @available(*, deprecated, message: "deprecated")
    public struct DeprecatedWarningSubClass_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.DeprecatedWarningSubClass
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.DeprecatedWarningSubClass
        ) {
            self.value = value
        }
    }
    public struct ExportedContainedInheritor_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.ExportedContainedInheritor
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.ExportedContainedInheritor
        ) {
            self.value = value
        }
    }
    public struct InterfaceC_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.InterfaceC
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.InterfaceC
        ) {
            self.value = value
        }
    }
    @available(*, unavailable, message: "Unavailable type(s): ExportedKotlinPackages.org.kotlin.foo.SealedClassDeprecatedError")
    public struct NonDeprecatedSubClassA_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassA
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassA
        ) {
            self.value = value
        }
    }
    public struct NonDeprecatedSubClassB_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassB
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.NonDeprecatedSubClassB
        ) {
            self.value = value
        }
    }
    public struct NonSealedNonOptInClassA_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassA
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassA
        ) {
            self.value = value
        }
    }
    @_spi(org$kotlin$foo$OptInA)
    public struct NonSealedNonOptInClassB_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassB
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.NonSealedNonOptInClassB
        ) {
            self.value = value
        }
    }
    @_spi(org$kotlin$foo$OptInA) @_spi(org$kotlin$foo$OptInB)
    public struct NonSealedOptInClass_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.NonSealedOptInClass
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.NonSealedOptInClass
        ) {
            self.value = value
        }
    }
    public struct SealedInterfaceB_SealedType: KotlinRuntimeSupport.SealedType {
        public let value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB
        init(
            _ value: ExportedKotlinPackages.org.kotlin.foo.SealedInterfaceB
        ) {
            self.value = value
        }
    }
}

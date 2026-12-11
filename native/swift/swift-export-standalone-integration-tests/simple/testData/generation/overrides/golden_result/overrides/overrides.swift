@_implementationOnly import KotlinBridges_overrides
import KotlinRuntime
import KotlinRuntimeSupport

open class AbstractBase: KotlinRuntime.KotlinBase {
    open var abstractVal: Swift.Int32 {
        get {
            if Self.self == overrides.AbstractBase.self || Self.__kotlinIsDynamicWrapper {
                return AbstractBase_abstractVal_get(self.__externalRCRef())
            } else {
                fatalError("Cannot invoke the inherited implementation of abstract property 'overrides.AbstractBase.abstractVal': a Swift subclass must override it and must not call super.")
            }
        }
    }
    public override init() {
        precondition(Self.self != overrides.AbstractBase.self, "overrides.AbstractBase is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AbstractBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    public init(
        x: Swift.Int32
    ) {
        precondition(Self.self != overrides.AbstractBase.self, "overrides.AbstractBase is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AbstractBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, x); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func abstractFun1() -> Swift.Void {
        if Self.self == overrides.AbstractBase.self || Self.__kotlinIsDynamicWrapper {
            return { AbstractBase_abstractFun1(self.__externalRCRef()); return () }()
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'overrides.AbstractBase.abstractFun1': a Swift subclass must override it and must not call super.")
        }
    }
    open func abstractFun2() -> Swift.Void {
        if Self.self == overrides.AbstractBase.self || Self.__kotlinIsDynamicWrapper {
            return { AbstractBase_abstractFun2(self.__externalRCRef()); return () }()
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'overrides.AbstractBase.abstractFun2': a Swift subclass must override it and must not call super.")
        }
    }
}
open class AbstractDerived2: overrides.OpenDerived1 {
    public override init() {
        precondition(Self.self != overrides.AbstractDerived2.self, "overrides.AbstractDerived2 is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AbstractDerived2_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    public override init(
        x: Swift.Int32
    ) {
        precondition(Self.self != overrides.AbstractDerived2.self, "overrides.AbstractDerived2 is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AbstractDerived2_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, x); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open override func abstractFun1() -> Swift.Void {
        if Self.self == overrides.AbstractDerived2.self || Self.__kotlinIsDynamicWrapper {
            return { AbstractDerived2_abstractFun1(self.__externalRCRef()); return () }()
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'overrides.AbstractDerived2.abstractFun1': a Swift subclass must override it and must not call super.")
        }
    }
}
open class Child: overrides.Parent {
    open override var objectOptionalVar: overrides.Parent? {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return { switch Child_objectOptionalVar_get(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
            } else {
                return { switch Child_objectOptionalVar_get_direct(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
            }
        }
    }
    open override var objectVar: overrides.Parent {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Parent.__createClassWrapper(externalRCRef: Child_objectVar_get(self.__externalRCRef()))
            } else {
                return overrides.Parent.__createClassWrapper(externalRCRef: Child_objectVar_get_direct(self.__externalRCRef()))
            }
        }
    }
    open override var primitiveTypeVar: Swift.Int32 {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return Child_primitiveTypeVar_get(self.__externalRCRef())
            } else {
                return Child_primitiveTypeVar_get_direct(self.__externalRCRef())
            }
        }
    }
    open override var subtypeObjectVar: overrides.Child {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeObjectVar_get(self.__externalRCRef()))
            } else {
                return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeObjectVar_get_direct(self.__externalRCRef()))
            }
        }
    }
    open override var subtypeOptionalObjectVar: overrides.Child {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeOptionalObjectVar_get(self.__externalRCRef()))
            } else {
                return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeOptionalObjectVar_get_direct(self.__externalRCRef()))
            }
        }
    }
    open override var subtypeOptionalPrimitiveVar: Swift.Int32 {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return Child_subtypeOptionalPrimitiveVar_get(self.__externalRCRef())
            } else {
                return Child_subtypeOptionalPrimitiveVar_get_direct(self.__externalRCRef())
            }
        }
    }
    open override var subtypeValToVar: overrides.Child {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeValToVar_get(self.__externalRCRef()))
            } else {
                return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeValToVar_get_direct(self.__externalRCRef()))
            }
        }
        set {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return { Child_subtypeValToVar_set__TypesOfArguments__overrides_Child__(self.__externalRCRef(), newValue.__externalRCRef()); return () }()
            } else {
                return { Child_subtypeValToVar_set__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), newValue.__externalRCRef()); return () }()
            }
        }
    }
    open override var valToVar: Swift.Int32 {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return Child_valToVar_get(self.__externalRCRef())
            } else {
                return Child_valToVar_get_direct(self.__externalRCRef())
            }
        }
        set {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return { Child_valToVar_set__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), newValue); return () }()
            } else {
                return { Child_valToVar_set__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), newValue); return () }()
            }
        }
    }
    open override var varToVar: Swift.Int32 {
        get {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return Child_varToVar_get(self.__externalRCRef())
            } else {
                return Child_varToVar_get_direct(self.__externalRCRef())
            }
        }
        set {
            if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
                return { Child_varToVar_set__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), newValue); return () }()
            } else {
                return { Child_varToVar_set__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), newValue); return () }()
            }
        }
    }
    public init(
        value: Swift.Int32
    ) {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.Child.self {
             __kt = __root___Child_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Child_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, value); return () }()
    }
    public override init(
        value: Swift.String
    ) {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.Child.self {
             __kt = __root___Child_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Child_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_String__(__kt, value); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public init(
        nullable: Swift.Int32,
        poly: overrides.Parent,
        nullablePoly: overrides.Parent
    ) {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.Child.self {
             __kt = __root___Child_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Child_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32_overrides_Parent_overrides_Parent__(__kt, nullable, poly.__externalRCRef(), nullablePoly.__externalRCRef()); return () }()
    }
    open override func actuallyOverride(
        nullable: Swift.Int32?,
        poly: overrides.Parent,
        nullablePoly: overrides.Parent?
    ) -> Swift.Void {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return { Child_actuallyOverride__TypesOfArguments__Swift_Optional_Swift_Int32__overrides_Parent_Swift_Optional_overrides_Parent___(self.__externalRCRef(), nullable.map { it in NSNumber(value: it) } ?? nil, poly.__externalRCRef(), nullablePoly.map { it in it.__externalRCRef() } ?? nil); return () }()
        } else {
            return { Child_actuallyOverride__TypesOfArguments__Swift_Optional_Swift_Int32__overrides_Parent_Swift_Optional_overrides_Parent____direct(self.__externalRCRef(), nullable.map { it in NSNumber(value: it) } ?? nil, poly.__externalRCRef(), nullablePoly.map { it in it.__externalRCRef() } ?? nil); return () }()
        }
    }
    open override func contains(
        element: Swift.Int32
    ) -> Swift.Bool {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return Child_contains__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), element)
        } else {
            return Child_contains__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), element)
        }
    }
    public final override func finalOverrideFunc() -> Swift.Void {
        return { Child_finalOverrideFunc(self.__externalRCRef()); return () }()
    }
    open override func functionTypeFunc(
        arg: @escaping (overrides.Child) -> overrides.Parent
    ) -> (overrides.Child) -> overrides.Parent {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return {
            let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Child_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent__(self.__externalRCRef(), Unmanaged.passRetained((arg as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()), options: .asBestFittingWrapper)
            return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
        }()
        } else {
            return {
            let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Child_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent___direct(self.__externalRCRef(), Unmanaged.passRetained((arg as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()), options: .asBestFittingWrapper)
            return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
        }()
        }
    }
    open func genericReturnTypeFunc() -> [overrides.Child] {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return Child_genericReturnTypeFunc(self.__externalRCRef()) as! Swift.Array<overrides.Child>
        } else {
            return Child_genericReturnTypeFunc_direct(self.__externalRCRef()) as! Swift.Array<overrides.Child>
        }
    }
    open func nonoverride() -> Swift.Never {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return { Child_nonoverride(self.__externalRCRef()); fatalError() }()
        } else {
            return { Child_nonoverride_direct(self.__externalRCRef()); fatalError() }()
        }
    }
    open override func objectFunc(
        arg: overrides.Child
    ) -> overrides.Parent {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return overrides.Parent.__createClassWrapper(externalRCRef: Child_objectFunc__TypesOfArguments__overrides_Child__(self.__externalRCRef(), arg.__externalRCRef()))
        } else {
            return overrides.Parent.__createClassWrapper(externalRCRef: Child_objectFunc__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), arg.__externalRCRef()))
        }
    }
    open override func objectOptionalFunc(
        arg: overrides.Child
    ) -> overrides.Parent? {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return { switch Child_objectOptionalFunc__TypesOfArguments__overrides_Child__(self.__externalRCRef(), arg.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
        } else {
            return { switch Child_objectOptionalFunc__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), arg.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
        }
    }
    open override func overrideChainFunc() -> Swift.Void {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return { Child_overrideChainFunc(self.__externalRCRef()); return () }()
        } else {
            return { Child_overrideChainFunc_direct(self.__externalRCRef()); return () }()
        }
    }
    open override func primitiveTypeFunc(
        arg: Swift.Int32
    ) -> Swift.Int32 {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return Child_primitiveTypeFunc__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), arg)
        } else {
            return Child_primitiveTypeFunc__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), arg)
        }
    }
    open override func subtypeObjectFunc(
        arg: overrides.Child
    ) -> overrides.Child {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeObjectFunc__TypesOfArguments__overrides_Child__(self.__externalRCRef(), arg.__externalRCRef()))
        } else {
            return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeObjectFunc__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), arg.__externalRCRef()))
        }
    }
    open override func subtypeOptionalObjectFunc() -> overrides.Child {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeOptionalObjectFunc(self.__externalRCRef()))
        } else {
            return overrides.Child.__createClassWrapper(externalRCRef: Child_subtypeOptionalObjectFunc_direct(self.__externalRCRef()))
        }
    }
    open override func subtypeOptionalPrimitiveFunc() -> Swift.Int32 {
        if Self.self == overrides.Child.self || Self.__kotlinIsDynamicWrapper {
            return Child_subtypeOptionalPrimitiveFunc(self.__externalRCRef())
        } else {
            return Child_subtypeOptionalPrimitiveFunc_direct(self.__externalRCRef())
        }
    }
    public static func ~=(
        this: overrides.Child,
        element: Swift.Int32
    ) -> Swift.Bool {
        this.contains(element: element)
    }
}
public final class GrandChild: overrides.Child {
    public override init(
        value: Swift.Int32
    ) {
        let __kt = __root___GrandChild_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___GrandChild_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, value); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public override func finalOverrideHopFunc() -> Swift.Void {
        return { GrandChild_finalOverrideHopFunc(self.__externalRCRef()); return () }()
    }
    public override func hopFunc() -> Swift.Void {
        return { GrandChild_hopFunc(self.__externalRCRef()); return () }()
    }
    public override func overrideChainFunc() -> Swift.Void {
        return { GrandChild_overrideChainFunc(self.__externalRCRef()); return () }()
    }
}
open class OpenDerived1: overrides.AbstractBase {
    open override var abstractVal: Swift.Int32 {
        get {
            if Self.self == overrides.OpenDerived1.self || Self.__kotlinIsDynamicWrapper {
                return OpenDerived1_abstractVal_get(self.__externalRCRef())
            } else {
                return OpenDerived1_abstractVal_get_direct(self.__externalRCRef())
            }
        }
    }
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.OpenDerived1.self {
             __kt = __root___OpenDerived1_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___OpenDerived1_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    public override init(
        x: Swift.Int32
    ) {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.OpenDerived1.self {
             __kt = __root___OpenDerived1_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___OpenDerived1_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, x); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open override func abstractFun1() -> Swift.Void {
        if Self.self == overrides.OpenDerived1.self || Self.__kotlinIsDynamicWrapper {
            return { OpenDerived1_abstractFun1(self.__externalRCRef()); return () }()
        } else {
            return { OpenDerived1_abstractFun1_direct(self.__externalRCRef()); return () }()
        }
    }
    open override func abstractFun2() -> Swift.Void {
        if Self.self == overrides.OpenDerived1.self || Self.__kotlinIsDynamicWrapper {
            return { OpenDerived1_abstractFun2(self.__externalRCRef()); return () }()
        } else {
            return { OpenDerived1_abstractFun2_direct(self.__externalRCRef()); return () }()
        }
    }
}
open class Parent: KotlinRuntime.KotlinBase {
    open var objectOptionalVar: overrides.Parent? {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return { switch Parent_objectOptionalVar_get(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
            } else {
                return { switch Parent_objectOptionalVar_get_direct(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
            }
        }
    }
    open var objectVar: overrides.Parent {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Parent.__createClassWrapper(externalRCRef: Parent_objectVar_get(self.__externalRCRef()))
            } else {
                return overrides.Parent.__createClassWrapper(externalRCRef: Parent_objectVar_get_direct(self.__externalRCRef()))
            }
        }
    }
    open var primitiveTypeVar: Swift.Int32 {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return Parent_primitiveTypeVar_get(self.__externalRCRef())
            } else {
                return Parent_primitiveTypeVar_get_direct(self.__externalRCRef())
            }
        }
    }
    open var subtypeObjectVar: overrides.Parent {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Parent.__createClassWrapper(externalRCRef: Parent_subtypeObjectVar_get(self.__externalRCRef()))
            } else {
                return overrides.Parent.__createClassWrapper(externalRCRef: Parent_subtypeObjectVar_get_direct(self.__externalRCRef()))
            }
        }
    }
    open var subtypeOptionalObjectVar: overrides.Parent? {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return { switch Parent_subtypeOptionalObjectVar_get(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
            } else {
                return { switch Parent_subtypeOptionalObjectVar_get_direct(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
            }
        }
    }
    open var subtypeOptionalPrimitiveVar: Swift.Int32? {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return Parent_subtypeOptionalPrimitiveVar_get(self.__externalRCRef()).map { it in it.int32Value }
            } else {
                return Parent_subtypeOptionalPrimitiveVar_get_direct(self.__externalRCRef()).map { it in it.int32Value }
            }
        }
    }
    open var subtypeValToVar: overrides.Parent {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return overrides.Parent.__createClassWrapper(externalRCRef: Parent_subtypeValToVar_get(self.__externalRCRef()))
            } else {
                return overrides.Parent.__createClassWrapper(externalRCRef: Parent_subtypeValToVar_get_direct(self.__externalRCRef()))
            }
        }
    }
    open var valToVar: Swift.Int32 {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return Parent_valToVar_get(self.__externalRCRef())
            } else {
                return Parent_valToVar_get_direct(self.__externalRCRef())
            }
        }
    }
    public final var value: Swift.String {
        get {
            return Parent_value_get(self.__externalRCRef())
        }
    }
    open var varToVar: Swift.Int32 {
        get {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return Parent_varToVar_get(self.__externalRCRef())
            } else {
                return Parent_varToVar_get_direct(self.__externalRCRef())
            }
        }
        set {
            if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
                return { Parent_varToVar_set__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), newValue); return () }()
            } else {
                return { Parent_varToVar_set__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), newValue); return () }()
            }
        }
    }
    public init(
        value: Swift.String
    ) {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.Parent.self {
             __kt = __root___Parent_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Parent_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_String__(__kt, value); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func actuallyOverride(
        nullable: Swift.Int32,
        poly: overrides.Child,
        nullablePoly: overrides.Child
    ) -> Swift.Void {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { Parent_actuallyOverride__TypesOfArguments__Swift_Int32_overrides_Child_overrides_Child__(self.__externalRCRef(), nullable, poly.__externalRCRef(), nullablePoly.__externalRCRef()); return () }()
        } else {
            return { Parent_actuallyOverride__TypesOfArguments__Swift_Int32_overrides_Child_overrides_Child___direct(self.__externalRCRef(), nullable, poly.__externalRCRef(), nullablePoly.__externalRCRef()); return () }()
        }
    }
    open func contains(
        element: Swift.Int32
    ) -> Swift.Bool {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return Parent_contains__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), element)
        } else {
            return Parent_contains__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), element)
        }
    }
    open func finalOverrideFunc() -> Swift.Void {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { Parent_finalOverrideFunc(self.__externalRCRef()); return () }()
        } else {
            return { Parent_finalOverrideFunc_direct(self.__externalRCRef()); return () }()
        }
    }
    open func finalOverrideHopFunc() -> Swift.Void {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { Parent_finalOverrideHopFunc(self.__externalRCRef()); return () }()
        } else {
            return { Parent_finalOverrideHopFunc_direct(self.__externalRCRef()); return () }()
        }
    }
    open func functionTypeFunc(
        arg: @escaping (overrides.Child) -> overrides.Parent
    ) -> (overrides.Child) -> overrides.Parent {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return {
            let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Parent_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent__(self.__externalRCRef(), Unmanaged.passRetained((arg as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()), options: .asBestFittingWrapper)
            return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
        }()
        } else {
            return {
            let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Parent_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent___direct(self.__externalRCRef(), Unmanaged.passRetained((arg as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()), options: .asBestFittingWrapper)
            return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
        }()
        }
    }
    open func genericReturnTypeFunc() -> [overrides.Parent] {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return Parent_genericReturnTypeFunc(self.__externalRCRef()) as! Swift.Array<overrides.Parent>
        } else {
            return Parent_genericReturnTypeFunc_direct(self.__externalRCRef()) as! Swift.Array<overrides.Parent>
        }
    }
    open func hopFunc() -> Swift.Void {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { Parent_hopFunc(self.__externalRCRef()); return () }()
        } else {
            return { Parent_hopFunc_direct(self.__externalRCRef()); return () }()
        }
    }
    open func nonoverride() -> Swift.Int32 {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return Parent_nonoverride(self.__externalRCRef())
        } else {
            return Parent_nonoverride_direct(self.__externalRCRef())
        }
    }
    open func objectFunc(
        arg: overrides.Child
    ) -> overrides.Parent {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return overrides.Parent.__createClassWrapper(externalRCRef: Parent_objectFunc__TypesOfArguments__overrides_Child__(self.__externalRCRef(), arg.__externalRCRef()))
        } else {
            return overrides.Parent.__createClassWrapper(externalRCRef: Parent_objectFunc__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), arg.__externalRCRef()))
        }
    }
    open func objectOptionalFunc(
        arg: overrides.Child
    ) -> overrides.Parent? {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { switch Parent_objectOptionalFunc__TypesOfArguments__overrides_Child__(self.__externalRCRef(), arg.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
        } else {
            return { switch Parent_objectOptionalFunc__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), arg.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
        }
    }
    open func overrideChainFunc() -> Swift.Void {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { Parent_overrideChainFunc(self.__externalRCRef()); return () }()
        } else {
            return { Parent_overrideChainFunc_direct(self.__externalRCRef()); return () }()
        }
    }
    open func primitiveTypeFunc(
        arg: Swift.Int32
    ) -> Swift.Int32 {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return Parent_primitiveTypeFunc__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), arg)
        } else {
            return Parent_primitiveTypeFunc__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), arg)
        }
    }
    open func subtypeFunctionTypeFunc(
        arg: @escaping (overrides.Child) -> overrides.Parent
    ) -> (overrides.Child) -> overrides.Parent {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return {
            let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Parent_subtypeFunctionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent__(self.__externalRCRef(), Unmanaged.passRetained((arg as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()), options: .asBestFittingWrapper)
            return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
        }()
        } else {
            return {
            let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Parent_subtypeFunctionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent___direct(self.__externalRCRef(), Unmanaged.passRetained((arg as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()), options: .asBestFittingWrapper)
            return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
        }()
        }
    }
    open func subtypeObjectFunc(
        arg: overrides.Child
    ) -> overrides.Parent {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return overrides.Parent.__createClassWrapper(externalRCRef: Parent_subtypeObjectFunc__TypesOfArguments__overrides_Child__(self.__externalRCRef(), arg.__externalRCRef()))
        } else {
            return overrides.Parent.__createClassWrapper(externalRCRef: Parent_subtypeObjectFunc__TypesOfArguments__overrides_Child___direct(self.__externalRCRef(), arg.__externalRCRef()))
        }
    }
    open func subtypeOptionalObjectFunc() -> overrides.Parent? {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return { switch Parent_subtypeOptionalObjectFunc(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
        } else {
            return { switch Parent_subtypeOptionalObjectFunc_direct(self.__externalRCRef()) { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }()
        }
    }
    open func subtypeOptionalPrimitiveFunc() -> Swift.Int32? {
        if Self.self == overrides.Parent.self || Self.__kotlinIsDynamicWrapper {
            return Parent_subtypeOptionalPrimitiveFunc(self.__externalRCRef()).map { it in it.int32Value }
        } else {
            return Parent_subtypeOptionalPrimitiveFunc_direct(self.__externalRCRef()).map { it in it.int32Value }
        }
    }
    public static func ~=(
        this: overrides.Parent,
        element: Swift.Int32
    ) -> Swift.Bool {
        this.contains(element: element)
    }
}
open class RenamedInitBase: KotlinRuntime.KotlinBase {
    public final var a: Swift.Int32 {
        get {
            return RenamedInitBase_a_get(self.__externalRCRef())
        }
    }
    public init(
        a: Swift.Int32
    ) {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == overrides.RenamedInitBase.self {
             __kt = __root___RenamedInitBase_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___RenamedInitBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, a); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class RenamedInitDerived: overrides.RenamedInitBase {
    public var b: Swift.Int32 {
        get {
            return RenamedInitDerived_b_get(self.__externalRCRef())
        }
    }
    public init(
        b: Swift.Int32
    ) {
        let __kt = __root___RenamedInitDerived_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___RenamedInitDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, b); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class SameInitDerived: overrides.RenamedInitBase {
    public override init(
        a: Swift.Int32
    ) {
        let __kt = __root___SameInitDerived_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___SameInitDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, a); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
@_cdecl("AbstractBase_abstractFun1__reverse_swift")
package func AbstractBase_abstractFun1__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.AbstractBase.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.abstractFun1()
    return { _result; return true }()
}

@_cdecl("AbstractBase_abstractFun2__reverse_swift")
package func AbstractBase_abstractFun2__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.AbstractBase.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.abstractFun2()
    return { _result; return true }()
}

@_cdecl("AbstractBase_abstractVal_get__reverse_swift")
package func AbstractBase_abstractVal_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.AbstractBase.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.abstractVal
    return _result
}

@_cdecl("AbstractDerived2_abstractFun1__reverse_swift")
package func AbstractDerived2_abstractFun1__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.AbstractDerived2.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.abstractFun1()
    return { _result; return true }()
}

@_cdecl("Child_actuallyOverride__TypesOfArguments__Swift_Optional_Swift_Int32__overrides_Parent_Swift_Optional_overrides_Parent_____reverse_swift")
package func Child_actuallyOverride__TypesOfArguments__Swift_Optional_Swift_Int32__overrides_Parent_Swift_Optional_overrides_Parent_____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ nullable: Foundation.NSNumber?, _ poly: Swift.UnsafeMutableRawPointer, _ nullablePoly: Swift.UnsafeMutableRawPointer?) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.actuallyOverride(nullable: nullable.map { it in it.int32Value }, poly: overrides.Parent.__createClassWrapper(externalRCRef: poly), nullablePoly: { switch nullablePoly { case nil: .none; case let res?: overrides.Parent.__createClassWrapper(externalRCRef: res); } }())
    return { _result; return true }()
}

@_cdecl("Child_contains__TypesOfArguments__Swift_Int32____reverse_swift")
package func Child_contains__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ element: Swift.Int32) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Bool = _self.contains(element: element)
    return _result
}

@_cdecl("Child_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent____reverse_swift")
package func Child_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: (overrides.Child) -> overrides.Parent = _self.functionTypeFunc(arg: {
    let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: arg, options: .asBestFittingWrapper)
    return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
}())
    return Unmanaged.passRetained((_result as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()
}

@_cdecl("Child_genericReturnTypeFunc__reverse_swift")
package func Child_genericReturnTypeFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Any {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Array<overrides.Child> = _self.genericReturnTypeFunc()
    return _result
}

@_cdecl("Child_nonoverride__reverse_swift")
package func Child_nonoverride__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Never = _self.nonoverride()
    return { _result }()
}

@_cdecl("Child_objectFunc__TypesOfArguments__overrides_Child____reverse_swift")
package func Child_objectFunc__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.objectFunc(arg: overrides.Child.__createClassWrapper(externalRCRef: arg))
    return _result.__externalRCRef()
}

@_cdecl("Child_objectOptionalFunc__TypesOfArguments__overrides_Child____reverse_swift")
package func Child_objectOptionalFunc__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<overrides.Parent> = _self.objectOptionalFunc(arg: overrides.Child.__createClassWrapper(externalRCRef: arg))
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Child_objectOptionalVar_get__reverse_swift")
package func Child_objectOptionalVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<overrides.Parent> = _self.objectOptionalVar
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Child_objectVar_get__reverse_swift")
package func Child_objectVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.objectVar
    return _result.__externalRCRef()
}

@_cdecl("Child_overrideChainFunc__reverse_swift")
package func Child_overrideChainFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.overrideChainFunc()
    return { _result; return true }()
}

@_cdecl("Child_primitiveTypeFunc__TypesOfArguments__Swift_Int32____reverse_swift")
package func Child_primitiveTypeFunc__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.Int32) -> Swift.Int32 {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.primitiveTypeFunc(arg: arg)
    return _result
}

@_cdecl("Child_primitiveTypeVar_get__reverse_swift")
package func Child_primitiveTypeVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.primitiveTypeVar
    return _result
}

@_cdecl("Child_subtypeObjectFunc__TypesOfArguments__overrides_Child____reverse_swift")
package func Child_subtypeObjectFunc__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Child = _self.subtypeObjectFunc(arg: overrides.Child.__createClassWrapper(externalRCRef: arg))
    return _result.__externalRCRef()
}

@_cdecl("Child_subtypeObjectVar_get__reverse_swift")
package func Child_subtypeObjectVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Child = _self.subtypeObjectVar
    return _result.__externalRCRef()
}

@_cdecl("Child_subtypeOptionalObjectFunc__reverse_swift")
package func Child_subtypeOptionalObjectFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Child = _self.subtypeOptionalObjectFunc()
    return _result.__externalRCRef()
}

@_cdecl("Child_subtypeOptionalObjectVar_get__reverse_swift")
package func Child_subtypeOptionalObjectVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Child = _self.subtypeOptionalObjectVar
    return _result.__externalRCRef()
}

@_cdecl("Child_subtypeOptionalPrimitiveFunc__reverse_swift")
package func Child_subtypeOptionalPrimitiveFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.subtypeOptionalPrimitiveFunc()
    return _result
}

@_cdecl("Child_subtypeOptionalPrimitiveVar_get__reverse_swift")
package func Child_subtypeOptionalPrimitiveVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.subtypeOptionalPrimitiveVar
    return _result
}

@_cdecl("Child_subtypeValToVar_get__reverse_swift")
package func Child_subtypeValToVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Child = _self.subtypeValToVar
    return _result.__externalRCRef()
}

@_cdecl("Child_subtypeValToVar_set__TypesOfArguments__overrides_Child____reverse_swift")
package func Child_subtypeValToVar_set__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = { _self.subtypeValToVar = overrides.Child.__createClassWrapper(externalRCRef: newValue) }()
    return { _result; return true }()
}

@_cdecl("Child_valToVar_get__reverse_swift")
package func Child_valToVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.valToVar
    return _result
}

@_cdecl("Child_valToVar_set__TypesOfArguments__Swift_Int32____reverse_swift")
package func Child_valToVar_set__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.Int32) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = { _self.valToVar = newValue }()
    return { _result; return true }()
}

@_cdecl("Child_varToVar_get__reverse_swift")
package func Child_varToVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.varToVar
    return _result
}

@_cdecl("Child_varToVar_set__TypesOfArguments__Swift_Int32____reverse_swift")
package func Child_varToVar_set__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.Int32) -> Swift.Bool {
    let _self = overrides.Child.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = { _self.varToVar = newValue }()
    return { _result; return true }()
}

@_cdecl("OpenDerived1_abstractFun1__reverse_swift")
package func OpenDerived1_abstractFun1__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.OpenDerived1.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.abstractFun1()
    return { _result; return true }()
}

@_cdecl("OpenDerived1_abstractFun2__reverse_swift")
package func OpenDerived1_abstractFun2__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.OpenDerived1.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.abstractFun2()
    return { _result; return true }()
}

@_cdecl("OpenDerived1_abstractVal_get__reverse_swift")
package func OpenDerived1_abstractVal_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.OpenDerived1.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.abstractVal
    return _result
}

@_cdecl("Parent_actuallyOverride__TypesOfArguments__Swift_Int32_overrides_Child_overrides_Child____reverse_swift")
package func Parent_actuallyOverride__TypesOfArguments__Swift_Int32_overrides_Child_overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ nullable: Swift.Int32, _ poly: Swift.UnsafeMutableRawPointer, _ nullablePoly: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.actuallyOverride(nullable: nullable, poly: overrides.Child.__createClassWrapper(externalRCRef: poly), nullablePoly: overrides.Child.__createClassWrapper(externalRCRef: nullablePoly))
    return { _result; return true }()
}

@_cdecl("Parent_contains__TypesOfArguments__Swift_Int32____reverse_swift")
package func Parent_contains__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ element: Swift.Int32) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Bool = _self.contains(element: element)
    return _result
}

@_cdecl("Parent_finalOverrideFunc__reverse_swift")
package func Parent_finalOverrideFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.finalOverrideFunc()
    return { _result; return true }()
}

@_cdecl("Parent_finalOverrideHopFunc__reverse_swift")
package func Parent_finalOverrideHopFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.finalOverrideHopFunc()
    return { _result; return true }()
}

@_cdecl("Parent_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent____reverse_swift")
package func Parent_functionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: (overrides.Child) -> overrides.Parent = _self.functionTypeFunc(arg: {
    let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: arg, options: .asBestFittingWrapper)
    return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
}())
    return Unmanaged.passRetained((_result as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()
}

@_cdecl("Parent_genericReturnTypeFunc__reverse_swift")
package func Parent_genericReturnTypeFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Any {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Array<overrides.Parent> = _self.genericReturnTypeFunc()
    return _result
}

@_cdecl("Parent_hopFunc__reverse_swift")
package func Parent_hopFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.hopFunc()
    return { _result; return true }()
}

@_cdecl("Parent_nonoverride__reverse_swift")
package func Parent_nonoverride__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.nonoverride()
    return _result
}

@_cdecl("Parent_objectFunc__TypesOfArguments__overrides_Child____reverse_swift")
package func Parent_objectFunc__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.objectFunc(arg: overrides.Child.__createClassWrapper(externalRCRef: arg))
    return _result.__externalRCRef()
}

@_cdecl("Parent_objectOptionalFunc__TypesOfArguments__overrides_Child____reverse_swift")
package func Parent_objectOptionalFunc__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<overrides.Parent> = _self.objectOptionalFunc(arg: overrides.Child.__createClassWrapper(externalRCRef: arg))
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Parent_objectOptionalVar_get__reverse_swift")
package func Parent_objectOptionalVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<overrides.Parent> = _self.objectOptionalVar
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Parent_objectVar_get__reverse_swift")
package func Parent_objectVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.objectVar
    return _result.__externalRCRef()
}

@_cdecl("Parent_overrideChainFunc__reverse_swift")
package func Parent_overrideChainFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = _self.overrideChainFunc()
    return { _result; return true }()
}

@_cdecl("Parent_primitiveTypeFunc__TypesOfArguments__Swift_Int32____reverse_swift")
package func Parent_primitiveTypeFunc__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.Int32) -> Swift.Int32 {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.primitiveTypeFunc(arg: arg)
    return _result
}

@_cdecl("Parent_primitiveTypeVar_get__reverse_swift")
package func Parent_primitiveTypeVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.primitiveTypeVar
    return _result
}

@_cdecl("Parent_subtypeFunctionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent____reverse_swift")
package func Parent_subtypeFunctionTypeFunc__TypesOfArguments__U28overrides_ChildU29202D_U20overrides_Parent____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: (overrides.Child) -> overrides.Parent = _self.subtypeFunctionTypeFunc(arg: {
    let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: arg, options: .asBestFittingWrapper)
    return { _1 in return overrides.Parent.__createClassWrapper(externalRCRef: overrides_internal_functional_type_caller_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(pointerToBlock.__externalRCRef(), _1.__externalRCRef())) }
}())
    return Unmanaged.passRetained((_result as (overrides.Child) -> overrides.Parent) as AnyObject).toOpaque()
}

@_cdecl("Parent_subtypeObjectFunc__TypesOfArguments__overrides_Child____reverse_swift")
package func Parent_subtypeObjectFunc__TypesOfArguments__overrides_Child____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ arg: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.subtypeObjectFunc(arg: overrides.Child.__createClassWrapper(externalRCRef: arg))
    return _result.__externalRCRef()
}

@_cdecl("Parent_subtypeObjectVar_get__reverse_swift")
package func Parent_subtypeObjectVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.subtypeObjectVar
    return _result.__externalRCRef()
}

@_cdecl("Parent_subtypeOptionalObjectFunc__reverse_swift")
package func Parent_subtypeOptionalObjectFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<overrides.Parent> = _self.subtypeOptionalObjectFunc()
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Parent_subtypeOptionalObjectVar_get__reverse_swift")
package func Parent_subtypeOptionalObjectVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<overrides.Parent> = _self.subtypeOptionalObjectVar
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Parent_subtypeOptionalPrimitiveFunc__reverse_swift")
package func Parent_subtypeOptionalPrimitiveFunc__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Foundation.NSNumber? {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<Swift.Int32> = _self.subtypeOptionalPrimitiveFunc()
    return _result.map { it in NSNumber(value: it) } ?? nil
}

@_cdecl("Parent_subtypeOptionalPrimitiveVar_get__reverse_swift")
package func Parent_subtypeOptionalPrimitiveVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Foundation.NSNumber? {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Optional<Swift.Int32> = _self.subtypeOptionalPrimitiveVar
    return _result.map { it in NSNumber(value: it) } ?? nil
}

@_cdecl("Parent_subtypeValToVar_get__reverse_swift")
package func Parent_subtypeValToVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: overrides.Parent = _self.subtypeValToVar
    return _result.__externalRCRef()
}

@_cdecl("Parent_valToVar_get__reverse_swift")
package func Parent_valToVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.valToVar
    return _result
}

@_cdecl("Parent_varToVar_get__reverse_swift")
package func Parent_varToVar_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.Int32 {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Int32 = _self.varToVar
    return _result
}

@_cdecl("Parent_varToVar_set__TypesOfArguments__Swift_Int32____reverse_swift")
package func Parent_varToVar_set__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.Int32) -> Swift.Bool {
    let _self = overrides.Parent.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.Void = { _self.varToVar = newValue }()
    return { _result; return true }()
}

@_cdecl("overrides_internal_functional_type_callee_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__")
package func overrides_internal_functional_type_callee_overridesU2EParent__TypesOfArguments__Swift_UnsafeMutableRawPointer_overrides_Child__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _result: overrides.Parent = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (overrides.Child) -> overrides.Parent)(overrides.Child.__createClassWrapper(externalRCRef: _1))
    return _result.__externalRCRef()
}

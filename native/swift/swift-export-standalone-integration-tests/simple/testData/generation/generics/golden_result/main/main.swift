@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport
import KotlinStdlib

public typealias BFun = (any main.B) -> Swift.Void
public typealias BoxFun = () -> main.Box
public typealias BoxFunIn = (main.Box) -> Swift.Int32
public typealias ComparableAlias = any ExportedKotlinPackages.kotlin.Comparable
public typealias ListAlias = [(any KotlinRuntimeSupport._KotlinBridgeable)?]
public typealias RetList = () -> [(any KotlinRuntimeSupport._KotlinBridgeable)?]
public typealias TakeList = ([(any KotlinRuntimeSupport._KotlinBridgeable)?]) -> Swift.Void
public protocol A: KotlinRuntime.KotlinBase, main._A {
    var foo: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get
    }
}
public protocol AFactory: KotlinRuntime.KotlinBase, main._AFactory {
    func create() -> any main.A
}
public protocol B: KotlinRuntime.KotlinBase, main._B {
    var foo: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get
    }
}
public protocol BoxSource: KotlinRuntime.KotlinBase, main._BoxSource {
    func box() -> main.Box
}
public protocol Consumer: KotlinRuntime.KotlinBase, main._Consumer {
    func consume(
        item: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> Swift.Void
}
public protocol ConsumerProducer: KotlinRuntime.KotlinBase, main.Consumer, main.Producer, main._ConsumerProducer {
}
public protocol Foo: KotlinRuntime.KotlinBase, main._Foo {
}
public protocol Processor: KotlinRuntime.KotlinBase, main._Processor {
    func process(
        input: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> (any KotlinRuntimeSupport._KotlinBridgeable)?
}
public protocol Producer: KotlinRuntime.KotlinBase, main._Producer {
    func produce() -> (any KotlinRuntimeSupport._KotlinBridgeable)?
}
public protocol Registry: KotlinRuntime.KotlinBase, main._Registry {
    var callbackUpperBound: (main.Box) -> Swift.Void {
        get
        set
    }
    func registerUpperBound(
        callback: @escaping (main.Box) -> Swift.Void
    ) -> Swift.Void
}
@objc(_main_A)
public protocol _A {
}
@objc(_main_AFactory)
public protocol _AFactory {
}
@objc(_main_B)
public protocol _B {
}
@objc(_main_BoxSource)
public protocol _BoxSource {
}
@objc(_main_Consumer)
public protocol _Consumer {
}
@objc(_main_ConsumerProducer)
public protocol _ConsumerProducer: main._Consumer, main._Producer {
}
@objc(_main_Foo)
public protocol _Foo {
}
@objc(_main_Processor)
public protocol _Processor {
}
@objc(_main_Producer)
public protocol _Producer {
}
@objc(_main_Registry)
public protocol _Registry {
}
public protocol __A: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __AFactory: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __B: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __BoxSource: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __Consumer: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __ConsumerProducer: KotlinRuntimeSupport._KotlinBridgeable, main.__Consumer, main.__Producer {
}
public protocol __Foo: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __Processor: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __Producer: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __Registry: KotlinRuntimeSupport._KotlinBridgeable {
}
public final class AnyConsumer: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___AnyConsumer_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AnyConsumer_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func consume(
        item: any KotlinRuntimeSupport._KotlinBridgeable
    ) -> Swift.Void {
        return { AnyConsumer_consume__TypesOfArguments__anyU20KotlinRuntimeSupport__KotlinBridgeable__(self.__externalRCRef(), item.__externalRCRef()); return () }()
    }
}
public final class ArrayBox: KotlinRuntime.KotlinBase {
    public var ints: ExportedKotlinPackages.kotlin.Array {
        get {
            return ExportedKotlinPackages.kotlin.Array.__createClassWrapper(externalRCRef: ArrayBox_ints_get(self.__externalRCRef()))
        }
    }
    public override init() {
        let __kt = __root___ArrayBox_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ArrayBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
open class Bar: KotlinRuntime.KotlinBase {
    public override init() {
        precondition(Self.self != main.Bar.self, "main.Bar is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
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
open class Box: KotlinRuntime.KotlinBase {
    public final var t: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch Box_t_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
    public init(
        t: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) {
        precondition(Self.self != main.Box.self, "main.Box is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Box_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt, t.map { it in it.__externalRCRef() } ?? nil); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class CPImpl: main.StringProducer {
    public override init() {
        let __kt = __root___CPImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___CPImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func consume(
        item: Swift.String
    ) -> Swift.Void {
        return { CPImpl_consume__TypesOfArguments__Swift_String__(self.__externalRCRef(), item); return () }()
    }
}
public final class DefaultBox: main.Box {
    public override init(
        t: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) {
        let __kt = __root___DefaultBox_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___DefaultBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt, t.map { it in it.__externalRCRef() } ?? nil); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class Demo: KotlinRuntime.KotlinBase {
    public var foo: Swift.Int32 {
        get {
            return Demo_foo_get(self.__externalRCRef())
        }
    }
    public override init() {
        let __kt = __root___Demo_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Demo_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class FunctionalBox: main.Box {
    public init() {
        let __kt = __root___FunctionalBox_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___FunctionalBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class GenericWithComparableUpperBound: KotlinRuntime.KotlinBase {
    public var t: any ExportedKotlinPackages.kotlin.Comparable {
        get {
            return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: GenericWithComparableUpperBound_t_get(self.__externalRCRef()), conformsTo: ExportedKotlinPackages.kotlin.Comparable.Type.self) as! any ExportedKotlinPackages.kotlin.Comparable
        }
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class Holder: KotlinRuntime.KotlinBase {
    public var xs: ExportedKotlinPackages.kotlin.Array {
        get {
            return ExportedKotlinPackages.kotlin.Array.__createClassWrapper(externalRCRef: Holder_xs_get(self.__externalRCRef()))
        }
    }
    public init(
        xs: ExportedKotlinPackages.kotlin.Array
    ) {
        let __kt = __root___Holder_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Holder_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_ExportedKotlinPackages_kotlin_Array__(__kt, xs.__externalRCRef()); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func headOrNull() -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
        return { switch Holder_headOrNull(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
    }
}
public final class HolderConstrained: KotlinRuntime.KotlinBase {
    public var xs: ExportedKotlinPackages.kotlin.Array {
        get {
            return ExportedKotlinPackages.kotlin.Array.__createClassWrapper(externalRCRef: HolderConstrained_xs_get(self.__externalRCRef()))
        }
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class IdentityProcessor: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___IdentityProcessor_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___IdentityProcessor_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func process(
        input: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
        return { switch IdentityProcessor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self.__externalRCRef(), input.map { it in it.__externalRCRef() } ?? nil) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
    }
}
open class OpenRegistry: KotlinRuntime.KotlinBase {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == main.OpenRegistry.self {
             __kt = __root___OpenRegistry_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___OpenRegistry_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public final func registerFinal(
        callback: @escaping (main.Box) -> Swift.Void
    ) -> Swift.Void {
        return { OpenRegistry_registerFinal__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(self.__externalRCRef(), Unmanaged.passRetained((callback as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
    }
}
public final class Pair: KotlinRuntime.KotlinBase {
    public var first: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch Pair_first_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
    public var second: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch Pair_second_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public init(
        first: (any KotlinRuntimeSupport._KotlinBridgeable)?,
        second: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) {
        let __kt = __root___Pair_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Pair_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt, first.map { it in it.__externalRCRef() } ?? nil, second.map { it in it.__externalRCRef() } ?? nil); return () }()
    }
}
public final class SimpleClass: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___SimpleClass_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___SimpleClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
open class StringProducer: KotlinRuntime.KotlinBase {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == main.StringProducer.self {
             __kt = __root___StringProducer_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___StringProducer_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func produce() -> Swift.String {
        if Self.self == main.StringProducer.self {
            return StringProducer_produce(self.__externalRCRef())
        } else {
            return StringProducer_produce_direct(self.__externalRCRef())
        }
    }
}
public final class TripleBox: main.Box {
    public init() {
        let __kt = __root___TripleBox_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___TripleBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public var bar: main.Holder {
    get {
        return main.Holder.__createClassWrapper(externalRCRef: __root___bar_get())
    }
}
public var baz: main.Holder {
    get {
        return main.Holder.__createClassWrapper(externalRCRef: __root___baz_get())
    }
}
public func a() -> any main.A {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___A(), conformsTo: main.A.Type.self) as! any main.A
}
public func bar(
    param1: (any KotlinRuntimeSupport._KotlinBridgeable)?,
    param2: (any KotlinRuntimeSupport._KotlinBridgeable)?
) -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
    return { switch __root___bar__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(param1.map { it in it.__externalRCRef() } ?? nil, param2.map { it in it.__externalRCRef() } ?? nil) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
}
public func createMap(
    pairs: [main.Pair]
) -> [Swift.AnyHashable?: (any KotlinRuntimeSupport._KotlinBridgeable)?] {
    return __root___createMap__TypesOfArguments__Swift_Array_main_Pair___(pairs) as! Swift.Dictionary<Swift.Optional<Swift.AnyHashable>,Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>
}
public func customFilter(
    _ receiver: [(any KotlinRuntimeSupport._KotlinBridgeable)?],
    predicate: @escaping ((any KotlinRuntimeSupport._KotlinBridgeable)?) -> Swift.Bool
) -> [(any KotlinRuntimeSupport._KotlinBridgeable)?] {
    return __root___customFilter__TypesOfArgumentsE__Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___U28Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_U29202D_U20Swift_Bool__(receiver.map { it in it as! NSObject? ?? NSNull() }, Unmanaged.passRetained((predicate as (Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>) -> Swift.Bool) as AnyObject).toOpaque()) as! Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>
}
public func foo(
    param1: (any KotlinRuntimeSupport._KotlinBridgeable)?,
    param2: (any KotlinRuntimeSupport._KotlinBridgeable)?
) -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
    return { switch __root___foo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(param1.map { it in it.__externalRCRef() } ?? nil, param2.map { it in it.__externalRCRef() } ?? nil) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
}
public func produceBox(
    box: @escaping (main.Box) -> Swift.Void
) -> Swift.Void {
    return { __root___produceBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(Unmanaged.passRetained((box as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func produceBoxStar(
    box: @escaping (main.Box) -> Swift.Void
) -> Swift.Void {
    return { __root___produceBoxStar__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(Unmanaged.passRetained((box as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func produceBoxUpperBound(
    box: @escaping (main.Box) -> Swift.Void
) -> Swift.Void {
    return { __root___produceBoxUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(Unmanaged.passRetained((box as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func produceCtxBox(
    box: @escaping (main.Box) -> Swift.Void
) -> Swift.Void {
    return { __root___produceCtxBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(Unmanaged.passRetained((box as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func produceExtBox(
    box: @escaping (main.Box) -> Swift.Void
) -> Swift.Void {
    return { __root___produceExtBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(Unmanaged.passRetained((box as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
public func returnBFun() -> main.BFun {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___returnBFun(), options: .asBestFittingWrapper)
        return { _1 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_anyU20main_B__(pointerToBlock.__externalRCRef(), _1.__externalRCRef()); return () }() }
    }()
}
public func returnBoxFun() -> main.BoxFun {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___returnBoxFun(), options: .asBestFittingWrapper)
        return { return main.Box.__createClassWrapper(externalRCRef: main_internal_functional_type_caller_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__(pointerToBlock.__externalRCRef())) }
    }()
}
public func returnGenericConstraintToGeneric(
    arg1: (any KotlinRuntimeSupport._KotlinBridgeable)?,
    arg2: (any KotlinRuntimeSupport._KotlinBridgeable)?
) -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
    return { switch __root___returnGenericConstraintToGeneric__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(arg1.map { it in it.__externalRCRef() } ?? nil, arg2.map { it in it.__externalRCRef() } ?? nil) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
}
public func returnListAlias() -> main.ListAlias {
    return __root___returnListAlias() as! Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>
}
public func returnMutableList() -> any ExportedKotlinPackages.kotlin.collections.MutableList {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___returnMutableList(), conformsTo: ExportedKotlinPackages.kotlin.collections.MutableList.Type.self) as! any ExportedKotlinPackages.kotlin.collections.MutableList
}
public func returnProduceBoxToCallback() -> (@escaping (main.Box) -> Swift.Void) -> Swift.Void {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___returnProduceBoxToCallback(), options: .asBestFittingWrapper)
        return { _1 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_U28main_BoxU29202D_U20Swift_Void__(pointerToBlock.__externalRCRef(), Unmanaged.passRetained((_1 as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }() }
    }()
}
public func returnRetListAlias() -> main.RetList {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___returnRetListAlias(), options: .asBestFittingWrapper)
        return { return main_internal_functional_type_caller_SwiftU2EArrayU3CSwiftU2EOptionalU3CanyU20KotlinRuntimeSupportU2E_KotlinBridgeableU3E3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__(pointerToBlock.__externalRCRef()) as! Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>> }
    }()
}
public func returnSomeBoxForArg(
    arg: (any KotlinRuntimeSupport._KotlinBridgeable)?
) -> main.Box {
    return main.Box.__createClassWrapper(externalRCRef: __root___returnSomeBoxForArg__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(arg.map { it in it.__externalRCRef() } ?? nil))
}
public func returnTakeList() -> ([Swift.String]) -> Swift.Void {
    return {
        let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: __root___returnTakeList(), options: .asBestFittingWrapper)
        return { _1 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_String___(pointerToBlock.__externalRCRef(), _1); return () }() }
    }()
}
public func takeBoxStarProjection(
    box: main.Box
) -> Swift.Void {
    return { __root___takeBoxStarProjection__TypesOfArguments__main_Box__(box.__externalRCRef()); return () }()
}
public func takeBoxUpperBound(
    box: main.Box
) -> Swift.Void {
    return { __root___takeBoxUpperBound__TypesOfArguments__main_Box__(box.__externalRCRef()); return () }()
}
public func takeBoxUpperBoundClosure(
    box: @escaping () -> main.Box
) -> Swift.Void {
    return { __root___takeBoxUpperBoundClosure__TypesOfArguments__U2829202D_U20main_Box__(Unmanaged.passRetained((box as () -> main.Box) as AnyObject).toOpaque()); return () }()
}
public func takeConsumerUpperBound(
    consumer: any main.Consumer
) -> Swift.Void {
    return { __root___takeConsumerUpperBound__TypesOfArguments__anyU20main_Consumer__(consumer.__externalRCRef()); return () }()
}
public func takeListAliasUpperBound(
    list: main.ListAlias
) -> Swift.Void {
    return { __root___takeListAliasUpperBound__TypesOfArguments__Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____(list.map { it in it as! NSObject? ?? NSNull() }); return () }()
}
public func takeListOfStrings(
    list: [Swift.String]
) -> Swift.Void {
    return { __root___takeListOfStrings__TypesOfArguments__Swift_Array_Swift_String___(list); return () }()
}
public func takeMutableListStarProjection(
    list: any ExportedKotlinPackages.kotlin.collections.MutableList
) -> Swift.Void {
    return { __root___takeMutableListStarProjection__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList__(list.__externalRCRef()); return () }()
}
public func takeMutableListUpperBound(
    list: any ExportedKotlinPackages.kotlin.collections.MutableList
) -> Swift.Void {
    return { __root___takeMutableListUpperBound__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList__(list.__externalRCRef()); return () }()
}
public func takeRetList(
    f: @escaping () -> [Swift.String]
) -> Swift.Void {
    return { __root___takeRetList__TypesOfArguments__U2829202D_U20Swift_Array_Swift_String___(Unmanaged.passRetained((f as () -> Swift.Array<Swift.String>) as AnyObject).toOpaque()); return () }()
}
public func takeTakeListAlias(
    f: @escaping main.TakeList
) -> Swift.Void {
    return { __root___takeTakeListAlias__TypesOfArguments__U28Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__U29202D_U20Swift_Void__(Unmanaged.passRetained((f as (Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>) -> Swift.Void) as AnyObject).toOpaque()); return () }()
}
@_documentation(visibility: internal)
extension main.A where Self : main.__A {
    public var foo: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch A_foo_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
}
extension main.A {
}
@_documentation(visibility: internal)
extension main.AFactory where Self : main.__AFactory {
    public func create() -> any main.A {
        return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: AFactory_create(self.__externalRCRef()), conformsTo: main.A.Type.self) as! any main.A
    }
}
extension main.AFactory {
}
extension [(any KotlinRuntimeSupport._KotlinBridgeable)?] {
    public func customFilter(
        predicate: @escaping ((any KotlinRuntimeSupport._KotlinBridgeable)?) -> Swift.Bool
    ) -> [(any KotlinRuntimeSupport._KotlinBridgeable)?] {
        let receiver = self
        return main.customFilter(receiver, predicate: predicate)
    }
}
@_documentation(visibility: internal)
extension main.B where Self : main.__B {
    public var foo: (any KotlinRuntimeSupport._KotlinBridgeable)? {
        get {
            return { switch B_foo_get(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
        }
    }
}
extension main.B {
}
@_documentation(visibility: internal)
extension main.BoxSource where Self : main.__BoxSource {
    public func box() -> main.Box {
        return main.Box.__createClassWrapper(externalRCRef: BoxSource_box(self.__externalRCRef()))
    }
}
extension main.BoxSource {
}
@_documentation(visibility: internal)
extension main.Consumer where Self : main.__Consumer {
    public func consume(
        item: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> Swift.Void {
        return { Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self.__externalRCRef(), item.map { it in it.__externalRCRef() } ?? nil); return () }()
    }
}
extension main.Consumer {
}
@_documentation(visibility: internal)
extension main.ConsumerProducer where Self : main.__ConsumerProducer {
}
extension main.ConsumerProducer {
}
@_documentation(visibility: internal)
extension main.Foo where Self : main.__Foo {
}
extension main.Foo {
}
@_documentation(visibility: internal)
extension main.Processor where Self : main.__Processor {
    public func process(
        input: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
        return { switch Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self.__externalRCRef(), input.map { it in it.__externalRCRef() } ?? nil) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
    }
}
extension main.Processor {
}
@_documentation(visibility: internal)
extension main.Producer where Self : main.__Producer {
    public func produce() -> (any KotlinRuntimeSupport._KotlinBridgeable)? {
        return { switch Producer_produce(self.__externalRCRef()) { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }()
    }
}
extension main.Producer {
}
@_documentation(visibility: internal)
extension main.Registry where Self : main.__Registry {
    public var callbackUpperBound: (main.Box) -> Swift.Void {
        get {
            return {
                let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: Registry_callbackUpperBound_get(self.__externalRCRef()), options: .asBestFittingWrapper)
                return { _1 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(pointerToBlock.__externalRCRef(), _1.__externalRCRef()); return () }() }
            }()
        }
        set {
            return { Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(self.__externalRCRef(), Unmanaged.passRetained((newValue as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
        }
    }
    public func registerUpperBound(
        callback: @escaping (main.Box) -> Swift.Void
    ) -> Swift.Void {
        return { Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(self.__externalRCRef(), Unmanaged.passRetained((callback as (main.Box) -> Swift.Void) as AnyObject).toOpaque()); return () }()
    }
}
extension main.Registry {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.Producer, main.__Producer where Wrapped : main._Producer {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.Consumer, main.__Consumer where Wrapped : main._Consumer {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.Processor, main.__Processor where Wrapped : main._Processor {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.ConsumerProducer, main.__ConsumerProducer where Wrapped : main._ConsumerProducer {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.A, main.__A where Wrapped : main._A {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.B, main.__B where Wrapped : main._B {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.AFactory, main.__AFactory where Wrapped : main._AFactory {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.Foo, main.__Foo where Wrapped : main._Foo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.Registry, main.__Registry where Wrapped : main._Registry {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.BoxSource, main.__BoxSource where Wrapped : main._BoxSource {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._Producer {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._Consumer {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._Processor {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._ConsumerProducer {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._A {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._B {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._AFactory {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._Foo {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._Registry {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._BoxSource {
}
@_cdecl("AFactory_create__reverse_swift")
package func AFactory_create__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.AFactory.Type.self) as! any main.AFactory
    let _result: any main.A = _self.create()
    return _result.__externalRCRef()
}

@_cdecl("A_foo_get__reverse_swift")
package func A_foo_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.A.Type.self) as! any main.A
    let _result: Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable> = _self.foo
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("B_foo_get__reverse_swift")
package func B_foo_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.B.Type.self) as! any main.B
    let _result: Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable> = _self.foo
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("BoxSource_box__reverse_swift")
package func BoxSource_box__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.BoxSource.Type.self) as! any main.BoxSource
    let _result: main.Box = _self.box()
    return _result.__externalRCRef()
}

@_cdecl("Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift")
package func Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ item: Swift.UnsafeMutableRawPointer?) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Consumer.Type.self) as! any main.Consumer
    let _result: Swift.Void = _self.consume(item: { switch item { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }())
    return { _result; return true }()
}

@_cdecl("Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift")
package func Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ input: Swift.UnsafeMutableRawPointer?) -> Swift.UnsafeMutableRawPointer? {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Processor.Type.self) as! any main.Processor
    let _result: Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable> = _self.process(input: { switch input { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }())
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Producer_produce__reverse_swift")
package func Producer_produce__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer? {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Producer.Type.self) as! any main.Producer
    let _result: Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable> = _self.produce()
    return _result.map { it in it.__externalRCRef() } ?? nil
}

@_cdecl("Registry_callbackUpperBound_get__reverse_swift")
package func Registry_callbackUpperBound_get__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Registry.Type.self) as! any main.Registry
    let _result: (main.Box) -> Swift.Void = _self.callbackUpperBound
    return Unmanaged.passRetained((_result as (main.Box) -> Swift.Void) as AnyObject).toOpaque()
}

@_cdecl("Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift")
package func Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ newValue: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Registry.Type.self) as! any main.Registry
    let _result: Swift.Void = { _self.callbackUpperBound = {
    let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: newValue, options: .asBestFittingWrapper)
    return { _1 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(pointerToBlock.__externalRCRef(), _1.__externalRCRef()); return () }() }
}() }()
    return { _result; return true }()
}

@_cdecl("Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift")
package func Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ callback: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Registry.Type.self) as! any main.Registry
    let _result: Swift.Void = _self.registerUpperBound(callback: {
    let pointerToBlock = KotlinRuntime.KotlinBase(__externalRCRefUnsafe: callback, options: .asBestFittingWrapper)
    return { _1 in return { main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(pointerToBlock.__externalRCRef(), _1.__externalRCRef()); return () }() }
}())
    return { _result; return true }()
}

@_cdecl("StringProducer_produce__reverse_swift")
package func StringProducer_produce__reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer) -> Swift.String {
    let _self = main.StringProducer.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self.produce()
    return _result
}

@_cdecl("main_internal_functional_type_callee_SwiftU2EArrayU3CSwiftU2EStringU3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
package func main_internal_functional_type_callee_SwiftU2EArrayU3CSwiftU2EStringU3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__(_ pointerToClosure: Swift.UnsafeMutableRawPointer) -> Any {
    let _result: Swift.Array<Swift.String> = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! () -> Swift.Array<Swift.String>)()
    return _result
}

@_cdecl("main_internal_functional_type_callee_SwiftU2EBool__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
package func main_internal_functional_type_callee_SwiftU2EBool__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer?) -> Swift.Bool {
    let _result: Swift.Bool = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>) -> Swift.Bool)({ switch _1 { case nil: .none; case let res?: KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: res); } }())
    return _result
}

@_cdecl("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____")
package func main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ _1: Any) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>) -> Swift.Void)(_1 as! Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>)
    return { _result; return true }()
}

@_cdecl("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__")
package func main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ _1: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (main.Box) -> Swift.Void)(main.Box.__createClassWrapper(externalRCRef: _1))
    return { _result; return true }()
}

@_cdecl("main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__")
package func main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(_ pointerToClosure: Swift.UnsafeMutableRawPointer, _ ctx0: Swift.UnsafeMutableRawPointer) -> Swift.Bool {
    let _result: Swift.Void = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! (main.Box) -> Swift.Void)((main.Box.__createClassWrapper(externalRCRef: ctx0)))
    return { _result; return true }()
}

@_cdecl("main_internal_functional_type_callee_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
package func main_internal_functional_type_callee_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__(_ pointerToClosure: Swift.UnsafeMutableRawPointer) -> Swift.UnsafeMutableRawPointer {
    let _result: main.Box = (Unmanaged<AnyObject>.fromOpaque(pointerToClosure).takeUnretainedValue() as! () -> main.Box)()
    return _result.__externalRCRef()
}

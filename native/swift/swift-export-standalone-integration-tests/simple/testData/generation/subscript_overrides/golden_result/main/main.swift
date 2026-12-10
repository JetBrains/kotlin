@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport

public protocol DefaultIndexed: KotlinRuntime.KotlinBase, main._DefaultIndexed {
    func _get(
        index: Swift.Int32
    ) -> Swift.String
}
public protocol DerivedDefaultIndexed: KotlinRuntime.KotlinBase, main.DefaultIndexed, main._DerivedDefaultIndexed {
    func _get(
        index: Swift.Int32
    ) -> Swift.String
}
public protocol DerivedIndexed: KotlinRuntime.KotlinBase, main.Indexed, main._DerivedIndexed {
    func _get(
        index: Swift.Int32
    ) -> Swift.String
}
public protocol DerivedReadWriteIndexed: KotlinRuntime.KotlinBase, main.Indexed, main._DerivedReadWriteIndexed {
    func _get(
        index: Swift.Int32
    ) -> Swift.String
    func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void
}
public protocol Indexed: KotlinRuntime.KotlinBase, main._Indexed {
    func _get(
        index: Swift.Int32
    ) -> Swift.String
}
@objc(_main_DefaultIndexed)
public protocol _DefaultIndexed {
}
@objc(_main_DerivedDefaultIndexed)
public protocol _DerivedDefaultIndexed: main._DefaultIndexed {
}
@objc(_main_DerivedIndexed)
public protocol _DerivedIndexed: main._Indexed {
}
@objc(_main_DerivedReadWriteIndexed)
public protocol _DerivedReadWriteIndexed: main._Indexed {
}
@objc(_main_Indexed)
public protocol _Indexed {
}
public protocol __DefaultIndexed: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __DerivedDefaultIndexed: KotlinRuntimeSupport._KotlinBridgeable, main.__DefaultIndexed {
}
public protocol __DerivedIndexed: KotlinRuntimeSupport._KotlinBridgeable, main.__Indexed {
}
public protocol __DerivedReadWriteIndexed: KotlinRuntimeSupport._KotlinBridgeable, main.__Indexed {
}
public protocol __Indexed: KotlinRuntimeSupport._KotlinBridgeable {
}
open class AbstractBase: KotlinRuntime.KotlinBase {
    public override init() {
        precondition(Self.self != main.AbstractBase.self, "main.AbstractBase is an abstract class and cannot be instantiated directly")
        let __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AbstractBase_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func _get(
        index: Swift.Int32
    ) -> Swift.String {
        if Self.self == main.AbstractBase.self {
            return AbstractBase_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
        } else {
            fatalError("Cannot invoke the inherited implementation of abstract member 'main.AbstractBase._get': a Swift subclass must override it and must not call super.")
        }
    }
    open subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
public final class AbstractImpl: main.AbstractBase {
    public override init() {
        let __kt = __root___AbstractImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___AbstractImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public override func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return AbstractImpl_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public override subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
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
    open func _get(
        index: Swift.Int32
    ) -> any KotlinRuntimeSupport._KotlinBridgeable {
        if Self.self == main.Base.self {
            return KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: Base_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index))
        } else {
            return KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: Base_get__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), index))
        }
    }
    open subscript(
        index: Swift.Int32
    ) -> any KotlinRuntimeSupport._KotlinBridgeable {
        get {
            _get(index: index)
        }
    }
}
public final class DefaultIndexedImpl: KotlinRuntime.KotlinBase, main.DefaultIndexed, main.__DefaultIndexed {
    public override init() {
        let __kt = __root___DefaultIndexedImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___DefaultIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
open class Derived: main.Base {
    public override init() {
         let __kt: Swift.UnsafeMutableRawPointer!
         if Self.self == main.Derived.self {
             __kt = __root___Derived_init_allocate()
         } else {
             __kt = _kotlinAllocInstanceForSwiftSubclass(Self.self)
         }
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Derived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    open func _get(
        index: Swift.Int32
    ) -> Swift.String {
        if Self.self == main.Derived.self {
            return Derived_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
        } else {
            return Derived_get__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), index)
        }
    }
    open subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
public final class DerivedDefaultIndexedImpl: KotlinRuntime.KotlinBase, main.DerivedDefaultIndexed, main.__DerivedDefaultIndexed {
    public override init() {
        let __kt = __root___DerivedDefaultIndexedImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___DerivedDefaultIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
public final class DerivedIndexedImpl: KotlinRuntime.KotlinBase, main.DerivedIndexed, main.__DerivedIndexed {
    public override init() {
        let __kt = __root___DerivedIndexedImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___DerivedIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DerivedIndexedImpl_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
public final class DerivedReadWriteIndexedImpl: KotlinRuntime.KotlinBase, main.DerivedReadWriteIndexed, main.__DerivedReadWriteIndexed {
    public var last: Swift.String {
        get {
            return DerivedReadWriteIndexedImpl_last_get(self.__externalRCRef())
        }
        set {
            return { DerivedReadWriteIndexedImpl_last_set__TypesOfArguments__Swift_String__(self.__externalRCRef(), newValue); return () }()
        }
    }
    public override init() {
        let __kt = __root___DerivedReadWriteIndexedImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___DerivedReadWriteIndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DerivedReadWriteIndexedImpl_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void {
        return { DerivedReadWriteIndexedImpl_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value); return () }()
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
        set(value) {
            _set(index: index, value: value)
        }
    }
}
public final class GrandDerived: main.Derived {
    public override init() {
        let __kt = __root___GrandDerived_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___GrandDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public override func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return GrandDerived_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void {
        return { GrandDerived_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value); return () }()
    }
    public override subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
        set(value) {
            _set(index: index, value: value)
        }
    }
}
public final class IndexedDerived: main.Base, main.Indexed, main.__Indexed {
    public override init() {
        let __kt = __root___IndexedDerived_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___IndexedDerived_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return IndexedDerived_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
public final class IndexedImpl: KotlinRuntime.KotlinBase, main.Indexed, main.__Indexed {
    public override init() {
        let __kt = __root___IndexedImpl_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___IndexedImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return IndexedImpl_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
public final class Overloading: main.Base {
    public override init() {
        let __kt = __root___Overloading_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Overloading_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        key: Swift.String
    ) -> Swift.String {
        return Overloading_get__TypesOfArguments__Swift_String__(self.__externalRCRef(), key)
    }
    public subscript(
        key: Swift.String
    ) -> Swift.String {
        get {
            _get(key: key)
        }
    }
}
@_documentation(visibility: internal)
extension main.DefaultIndexed where Self : main.__DefaultIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DefaultIndexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
}
extension main.DefaultIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DefaultIndexed_get__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.DerivedDefaultIndexed where Self : main.__DerivedDefaultIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
}
extension main.DerivedDefaultIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32___direct(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.DerivedIndexed where Self : main.__DerivedIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DerivedIndexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
}
extension main.DerivedIndexed {
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.DerivedReadWriteIndexed where Self : main.__DerivedReadWriteIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void {
        return { DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value); return () }()
    }
}
extension main.DerivedReadWriteIndexed {
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
        set(value) {
            _set(index: index, value: value)
        }
    }
}
@_documentation(visibility: internal)
extension main.Indexed where Self : main.__Indexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return Indexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
}
extension main.Indexed {
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.Indexed where Self : main.DerivedIndexedImpl {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return Indexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.Indexed where Self : main.DerivedReadWriteIndexedImpl {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return Indexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.Indexed, main.__Indexed where Wrapped : main._Indexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.DerivedIndexed, main.__DerivedIndexed where Wrapped : main._DerivedIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.DerivedReadWriteIndexed, main.__DerivedReadWriteIndexed where Wrapped : main._DerivedReadWriteIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.DefaultIndexed, main.__DefaultIndexed where Wrapped : main._DefaultIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.DerivedDefaultIndexed, main.__DerivedDefaultIndexed where Wrapped : main._DerivedDefaultIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._Indexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._DerivedIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._DerivedReadWriteIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._DefaultIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._DerivedDefaultIndexed {
}
@_cdecl("AbstractBase_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func AbstractBase_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = main.AbstractBase.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("Base_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func Base_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.UnsafeMutableRawPointer {
    let _self = main.Base.__createClassWrapper(externalRCRef: `self`)
    let _result: any KotlinRuntimeSupport._KotlinBridgeable = _self._get(index: index)
    return _result.__externalRCRef()
}

@_cdecl("DefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func DefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.DefaultIndexed.Type.self) as! any main.DefaultIndexed
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func DerivedDefaultIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.DerivedDefaultIndexed.Type.self) as! any main.DerivedDefaultIndexed
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("DerivedIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func DerivedIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.DerivedIndexed.Type.self) as! any main.DerivedIndexed
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func DerivedReadWriteIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.DerivedReadWriteIndexed.Type.self) as! any main.DerivedReadWriteIndexed
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift")
package func DerivedReadWriteIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32, _ value: Swift.String) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.DerivedReadWriteIndexed.Type.self) as! any main.DerivedReadWriteIndexed
    let _result: Swift.Void = _self._set(index: index, value: value)
    return { _result; return true }()
}

@_cdecl("Derived_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func Derived_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = main.Derived.__createClassWrapper(externalRCRef: `self`)
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("Indexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func Indexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.Indexed.Type.self) as! any main.Indexed
    let _result: Swift.String = _self._get(index: index)
    return _result
}

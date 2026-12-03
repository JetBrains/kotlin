@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport

public protocol ThrowingIndexed: KotlinRuntime.KotlinBase, main._ThrowingIndexed {
    func _get(
        index: Swift.Int32
    ) throws -> Swift.String
}
public protocol ThrowingIndexedWithSetter: KotlinRuntime.KotlinBase, main._ThrowingIndexedWithSetter {
    func _get(
        index: Swift.Int32
    ) throws -> Swift.String
    func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void
}
public protocol ThrowingSetterIndexed: KotlinRuntime.KotlinBase, main._ThrowingSetterIndexed {
    func _get(
        index: Swift.Int32
    ) -> Swift.String
    func _set(
        index: Swift.Int32,
        value: Swift.String
    ) throws -> Swift.Void
}
@objc(_main_ThrowingIndexed)
public protocol _ThrowingIndexed {
}
@objc(_main_ThrowingIndexedWithSetter)
public protocol _ThrowingIndexedWithSetter {
}
@objc(_main_ThrowingSetterIndexed)
public protocol _ThrowingSetterIndexed {
}
public protocol __ThrowingIndexed: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __ThrowingIndexedWithSetter: KotlinRuntimeSupport._KotlinBridgeable {
}
public protocol __ThrowingSetterIndexed: KotlinRuntimeSupport._KotlinBridgeable {
}
public final class ThrowingArithmetic: KotlinRuntime.KotlinBase {
    public var value: Swift.Int32 {
        get {
            return ThrowingArithmetic_value_get(self.__externalRCRef())
        }
    }
    public init(
        value: Swift.Int32
    ) {
        let __kt = __root___ThrowingArithmetic_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ThrowingArithmetic_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Int32__(__kt, value); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public static func +(
        this: main.ThrowingArithmetic,
        other: main.ThrowingArithmetic
    ) throws -> main.ThrowingArithmetic {
        try this._plus(other: other)
    }
    public static prefix func -(
        this: main.ThrowingArithmetic
    ) throws -> main.ThrowingArithmetic {
        try this._unaryMinus()
    }
    public static func <(
        this: main.ThrowingArithmetic,
        other: main.ThrowingArithmetic
    ) throws -> Swift.Bool {
        try this._compareTo(other: other) < 0
    }
    public static func <=(
        this: main.ThrowingArithmetic,
        other: main.ThrowingArithmetic
    ) throws -> Swift.Bool {
        try this._compareTo(other: other) <= 0
    }
    public static func >(
        this: main.ThrowingArithmetic,
        other: main.ThrowingArithmetic
    ) throws -> Swift.Bool {
        try this._compareTo(other: other) > 0
    }
    public static func >=(
        this: main.ThrowingArithmetic,
        other: main.ThrowingArithmetic
    ) throws -> Swift.Bool {
        try this._compareTo(other: other) >= 0
    }
    public func _compareTo(
        other: main.ThrowingArithmetic
    ) throws -> Swift.Int32 {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingArithmetic_compareTo__TypesOfArguments__main_ThrowingArithmetic__(self.__externalRCRef(), other.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
    public func _plus(
        other: main.ThrowingArithmetic
    ) throws -> main.ThrowingArithmetic {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingArithmetic_plus__TypesOfArguments__main_ThrowingArithmetic__(self.__externalRCRef(), other.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return main.ThrowingArithmetic.__createClassWrapper(externalRCRef: _result)
    }
    public func _unaryMinus() throws -> main.ThrowingArithmetic {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingArithmetic_unaryMinus(self.__externalRCRef(), &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return main.ThrowingArithmetic.__createClassWrapper(externalRCRef: _result)
    }
}
public final class ThrowingGetter: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___ThrowingGetter_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ThrowingGetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        index: Swift.Int32
    ) throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingGetter_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index, &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get throws {
            try _get(index: index)
        }
    }
}
public final class ThrowingGetterWithSetter: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___ThrowingGetterWithSetter_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ThrowingGetterWithSetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
    public func _get(
        index: Swift.Int32
    ) throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingGetterWithSetter_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index, &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void {
        return { ThrowingGetterWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value); return () }()
    }
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get throws {
            try _get(index: index)
        }
    }
}
public final class ThrowingSetter: KotlinRuntime.KotlinBase {
    public override init() {
        let __kt = __root___ThrowingSetter_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___ThrowingSetter_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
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
        return ThrowingSetter_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) throws -> Swift.Void {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingSetter_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value, &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return { _result; return () }()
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
extension main.ThrowingIndexed where Self : main.__ThrowingIndexed {
    public func _get(
        index: Swift.Int32
    ) throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingIndexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index, &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
}
extension main.ThrowingIndexed {
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get throws {
            try _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.ThrowingIndexedWithSetter where Self : main.__ThrowingIndexedWithSetter {
    public func _get(
        index: Swift.Int32
    ) throws -> Swift.String {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index, &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return _result
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) -> Swift.Void {
        return { ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value); return () }()
    }
}
extension main.ThrowingIndexedWithSetter {
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get throws {
            try _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension main.ThrowingSetterIndexed where Self : main.__ThrowingSetterIndexed {
    public func _get(
        index: Swift.Int32
    ) -> Swift.String {
        return ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index)
    }
    public func _set(
        index: Swift.Int32,
        value: Swift.String
    ) throws -> Swift.Void {
        var _out_error: UnsafeMutableRawPointer? = nil
        let _result = ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String__(self.__externalRCRef(), index, value, &_out_error)
        try KotlinRuntimeSupport.raiseKotlinError(_out_error)
        return { _result; return () }()
    }
}
extension main.ThrowingSetterIndexed {
    public subscript(
        index: Swift.Int32
    ) -> Swift.String {
        get {
            _get(index: index)
        }
    }
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.ThrowingIndexed, main.__ThrowingIndexed where Wrapped : main._ThrowingIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.ThrowingIndexedWithSetter, main.__ThrowingIndexedWithSetter where Wrapped : main._ThrowingIndexedWithSetter {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: main.ThrowingSetterIndexed, main.__ThrowingSetterIndexed where Wrapped : main._ThrowingSetterIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._ThrowingIndexed {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._ThrowingIndexedWithSetter {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: main._ThrowingSetterIndexed {
}
@_cdecl("ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func ThrowingIndexedWithSetter_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32, _ _out_error: Swift.UnsafeMutablePointer<Swift.UnsafeMutableRawPointer?>) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.ThrowingIndexedWithSetter.Type.self) as! any main.ThrowingIndexedWithSetter
    do {
        let _result: Swift.String = try _self._get(index: index)
        return _result
    } catch {
        _out_error.pointee = KotlinRuntimeSupport.kotlinThrowableRCRef(for: error)
        return ""
    }
}

@_cdecl("ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift")
package func ThrowingIndexedWithSetter_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32, _ value: Swift.String) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.ThrowingIndexedWithSetter.Type.self) as! any main.ThrowingIndexedWithSetter
    let _result: Swift.Void = _self._set(index: index, value: value)
    return { _result; return true }()
}

@_cdecl("ThrowingIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func ThrowingIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32, _ _out_error: Swift.UnsafeMutablePointer<Swift.UnsafeMutableRawPointer?>) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.ThrowingIndexed.Type.self) as! any main.ThrowingIndexed
    do {
        let _result: Swift.String = try _self._get(index: index)
        return _result
    } catch {
        _out_error.pointee = KotlinRuntimeSupport.kotlinThrowableRCRef(for: error)
        return ""
    }
}

@_cdecl("ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift")
package func ThrowingSetterIndexed_get__TypesOfArguments__Swift_Int32____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32) -> Swift.String {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.ThrowingSetterIndexed.Type.self) as! any main.ThrowingSetterIndexed
    let _result: Swift.String = _self._get(index: index)
    return _result
}

@_cdecl("ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift")
package func ThrowingSetterIndexed_set__TypesOfArguments__Swift_Int32_Swift_String____reverse_swift(_ `self`: Swift.UnsafeMutableRawPointer, _ index: Swift.Int32, _ value: Swift.String, _ _out_error: Swift.UnsafeMutablePointer<Swift.UnsafeMutableRawPointer?>) -> Swift.Bool {
    let _self = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: `self`, conformsTo: main.ThrowingSetterIndexed.Type.self) as! any main.ThrowingSetterIndexed
    do {
        let _result: Swift.Void = try _self._set(index: index, value: value)
        return { _result; return true }()
    } catch {
        _out_error.pointee = KotlinRuntimeSupport.kotlinThrowableRCRef(for: error)
        return false
    }
}

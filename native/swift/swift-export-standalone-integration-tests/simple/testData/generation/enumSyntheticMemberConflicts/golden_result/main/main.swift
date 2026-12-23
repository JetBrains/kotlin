@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport

public enum WithDescriptionFunction: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case A
    public var description: Swift.String {
        get {
            switch self {
            case .A: "A"
            default: fatalError()
            }
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .A: 0
            default: fatalError()
            }
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "A": self = .A
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<1 ~= rawValue else { return nil }
        self = WithDescriptionFunction.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        switch __root___WithDescriptionFunction_ordinal(__externalRCRefUnsafe) {
        case 0: self = .A
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .A: WithDescriptionFunction_A()
        default: fatalError()
        }
    }
    public func description(
        prefix: Swift.String
    ) -> Swift.String {
        return WithDescriptionFunction_description__TypesOfArguments__Swift_String__(self.__externalRCRef(), prefix)
    }
}
public enum WithRawValueFunction: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case A
    public var description: Swift.String {
        get {
            switch self {
            case .A: "A"
            default: fatalError()
            }
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .A: 0
            default: fatalError()
            }
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "A": self = .A
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<1 ~= rawValue else { return nil }
        self = WithRawValueFunction.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        switch __root___WithRawValueFunction_ordinal(__externalRCRefUnsafe) {
        case 0: self = .A
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .A: WithRawValueFunction_A()
        default: fatalError()
        }
    }
    public func rawValue(
        prefix: Swift.String
    ) -> Swift.String {
        return WithRawValueFunction_rawValue__TypesOfArguments__Swift_String__(self.__externalRCRef(), prefix)
    }
}
public enum WithRawValueProperty: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case A
    public var description: Swift.String {
        get {
            switch self {
            case .A: "A"
            default: fatalError()
            }
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .A: 0
            default: fatalError()
            }
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "A": self = .A
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<1 ~= rawValue else { return nil }
        self = WithRawValueProperty.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        switch __root___WithRawValueProperty_ordinal(__externalRCRefUnsafe) {
        case 0: self = .A
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .A: WithRawValueProperty_A()
        default: fatalError()
        }
    }
}
public final class NotAnEnum: KotlinRuntime.KotlinBase {
    public var rawValue: Swift.String {
        get {
            return NotAnEnum_rawValue_get(self.__externalRCRef())
        }
    }
    public init(
        rawValue: Swift.String
    ) {
        let __kt = __root___NotAnEnum_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___NotAnEnum_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_String__(__kt, rawValue); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}

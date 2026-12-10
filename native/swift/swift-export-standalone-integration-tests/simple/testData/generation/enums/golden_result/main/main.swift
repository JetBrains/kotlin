@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport
import KotlinStdlib

public enum Enum: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case a
    case b
    private static let __externalRCRef_a: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(Enum_a())
    private static let __externalRCRef_b: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(Enum_b())
    public var description: Swift.String {
        get {
            switch self {
            case .a: "a"
            case .b: "b"
            default: fatalError()
            }
        }
    }
    public var i: Swift.Int32 {
        get {
            return Enum_i_get(self.__externalRCRef())
        }
        set {
            return { Enum_i_set__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), newValue); return () }()
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .a: 0
            case .b: 1
            default: fatalError()
            }
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "a": self = .a
        case "b": self = .b
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<2 ~= rawValue else { return nil }
        self = Enum.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        defer { KotlinRuntimeSupport.UnsafeExternalRef.fromOpaque(__externalRCRefUnsafe).releaseAndDispose() }
        switch __root___Enum_ordinal(__externalRCRefUnsafe) {
        case 0: self = .a
        case 1: self = .b
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .a: Self.__externalRCRef_a.toOpaque()
        case .b: Self.__externalRCRef_b.toOpaque()
        default: fatalError()
        }
    }
    public func print() -> Swift.String {
        return Enum_print(self.__externalRCRef())
    }
}
public enum EnumSimple: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case FIRST
    case SECOND
    case LAST
    private static let __externalRCRef_FIRST: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumSimple_FIRST())
    private static let __externalRCRef_LAST: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumSimple_LAST())
    private static let __externalRCRef_SECOND: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumSimple_SECOND())
    public var description: Swift.String {
        get {
            switch self {
            case .FIRST: "FIRST"
            case .SECOND: "SECOND"
            case .LAST: "LAST"
            default: fatalError()
            }
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .FIRST: 0
            case .SECOND: 1
            case .LAST: 2
            default: fatalError()
            }
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "FIRST": self = .FIRST
        case "SECOND": self = .SECOND
        case "LAST": self = .LAST
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<3 ~= rawValue else { return nil }
        self = EnumSimple.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        defer { KotlinRuntimeSupport.UnsafeExternalRef.fromOpaque(__externalRCRefUnsafe).releaseAndDispose() }
        switch __root___EnumSimple_ordinal(__externalRCRefUnsafe) {
        case 0: self = .FIRST
        case 1: self = .SECOND
        case 2: self = .LAST
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .FIRST: Self.__externalRCRef_FIRST.toOpaque()
        case .SECOND: Self.__externalRCRef_SECOND.toOpaque()
        case .LAST: Self.__externalRCRef_LAST.toOpaque()
        default: fatalError()
        }
    }
}
public enum EnumWithAbstractMembers: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case YELLOW
    case SKY
    case MAGENTA
    private static let __externalRCRef_MAGENTA: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumWithAbstractMembers_MAGENTA())
    private static let __externalRCRef_SKY: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumWithAbstractMembers_SKY())
    private static let __externalRCRef_YELLOW: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumWithAbstractMembers_YELLOW())
    public var description: Swift.String {
        get {
            switch self {
            case .YELLOW: "YELLOW"
            case .SKY: "SKY"
            case .MAGENTA: "MAGENTA"
            default: fatalError()
            }
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .YELLOW: 0
            case .SKY: 1
            case .MAGENTA: 2
            default: fatalError()
            }
        }
    }
    public var red: Swift.Int32 {
        get {
            return EnumWithAbstractMembers_red_get(self.__externalRCRef())
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "YELLOW": self = .YELLOW
        case "SKY": self = .SKY
        case "MAGENTA": self = .MAGENTA
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<3 ~= rawValue else { return nil }
        self = EnumWithAbstractMembers.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        defer { KotlinRuntimeSupport.UnsafeExternalRef.fromOpaque(__externalRCRefUnsafe).releaseAndDispose() }
        switch __root___EnumWithAbstractMembers_ordinal(__externalRCRefUnsafe) {
        case 0: self = .YELLOW
        case 1: self = .SKY
        case 2: self = .MAGENTA
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .YELLOW: Self.__externalRCRef_YELLOW.toOpaque()
        case .SKY: Self.__externalRCRef_SKY.toOpaque()
        case .MAGENTA: Self.__externalRCRef_MAGENTA.toOpaque()
        default: fatalError()
        }
    }
    public func blue() -> Swift.Int32 {
        return EnumWithAbstractMembers_blue(self.__externalRCRef())
    }
    public func green() -> Swift.Int32 {
        return EnumWithAbstractMembers_green(self.__externalRCRef())
    }
    public func ordinalSquare() -> Swift.Int32 {
        return EnumWithAbstractMembers_ordinalSquare(self.__externalRCRef())
    }
}
public enum EnumWithMembers: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
    case NORTH
    case SOUTH
    private static let __externalRCRef_NORTH: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumWithMembers_NORTH())
    private static let __externalRCRef_SOUTH: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(EnumWithMembers_SOUTH())
    public var description: Swift.String {
        get {
            switch self {
            case .NORTH: "NORTH"
            case .SOUTH: "SOUTH"
            default: fatalError()
            }
        }
    }
    public var isNorth: Swift.Bool {
        get {
            return EnumWithMembers_isNorth_get(self.__externalRCRef())
        }
    }
    public var rawValue: Swift.Int32 {
        get {
            switch self {
            case .NORTH: 0
            case .SOUTH: 1
            default: fatalError()
            }
        }
    }
    public init?(
        _ description: Swift.String
    ) {
        switch description {
        case "NORTH": self = .NORTH
        case "SOUTH": self = .SOUTH
        default: return nil
        }
    }
    public init?(
        rawValue: Swift.Int32
    ) {
        guard 0..<2 ~= rawValue else { return nil }
        self = EnumWithMembers.allCases[Int(rawValue)]
    }
    public init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        defer { KotlinRuntimeSupport.UnsafeExternalRef.fromOpaque(__externalRCRefUnsafe).releaseAndDispose() }
        switch __root___EnumWithMembers_ordinal(__externalRCRefUnsafe) {
        case 0: self = .NORTH
        case 1: self = .SOUTH
        default: fatalError()
        }
    }
    public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
        return switch self {
        case .NORTH: Self.__externalRCRef_NORTH.toOpaque()
        case .SOUTH: Self.__externalRCRef_SOUTH.toOpaque()
        default: fatalError()
        }
    }
    public func foo() -> Swift.String {
        return EnumWithMembers_foo(self.__externalRCRef())
    }
}
public func enumId(
    e: ExportedKotlinPackages.kotlin.Enum
) -> ExportedKotlinPackages.kotlin.Enum {
    return ExportedKotlinPackages.kotlin.Enum.__createClassWrapper(externalRCRef: __root___enumId__TypesOfArguments__ExportedKotlinPackages_kotlin_Enum__(e.__externalRCRef()))
}
public func ewamEntries() -> any ExportedKotlinPackages.kotlin.enums.EnumEntries {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___ewamEntries(), conformsTo: ExportedKotlinPackages.kotlin.enums.EnumEntries.Type.self) as! any ExportedKotlinPackages.kotlin.enums.EnumEntries
}
public func ewamValues() -> ExportedKotlinPackages.kotlin.Array {
    return ExportedKotlinPackages.kotlin.Array.__createClassWrapper(externalRCRef: __root___ewamValues())
}
public func yellow() -> main.EnumWithAbstractMembers {
    return main.EnumWithAbstractMembers(__externalRCRefUnsafe: __root___yellow(), options: .asBestFittingWrapper)
}

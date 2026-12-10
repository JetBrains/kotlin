@_exported import ExportedKotlinPackages
@_implementationOnly import KotlinBridges_main
import KotlinRuntime
import KotlinRuntimeSupport

public final class Foo: KotlinRuntime.KotlinBase {
    public final class Inner: KotlinRuntime.KotlinBase {
        public init(
            outer__: main.Foo
        ) {
            let __kt = Foo_Inner_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { Foo_Inner_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Foo__(__kt, outer__.__externalRCRef()); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
    }
    public final class Nested: KotlinRuntime.KotlinBase {
        public override init() {
            let __kt = Foo_Nested_init_allocate()
            super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
            { Foo_Nested_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
        }
        package override init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
        }
        public static func +(
            this: main.Foo.Nested,
            other: Swift.Int32
        ) -> main.Foo.Nested {
            this._plus(other: other)
        }
        public func _plus(
            other: Swift.Int32
        ) -> main.Foo.Nested {
            return main.Foo.Nested.__createClassWrapper(externalRCRef: Foo_Nested_plus__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), other))
        }
    }
    public override init() {
        let __kt = __root___Foo_init_allocate()
        super.init(__externalRCRefUnsafe: __kt, options: .asBoundBridge);
        { __root___Foo_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt); return () }()
    }
    package override init(
        __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
        options: KotlinRuntime.KotlinBaseConstructionOptions
    ) {
        super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);
    }
}
extension ExportedKotlinPackages.a.b.c {
    public enum E: KotlinRuntimeSupport._KotlinBridgeable, Swift.CaseIterable, Swift.LosslessStringConvertible, Swift.RawRepresentable {
        case A
        case B
        case C
        private static let __externalRCRef_A: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(a_b_c_E_A())
        private static let __externalRCRef_B: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(a_b_c_E_B())
        private static let __externalRCRef_C: KotlinRuntimeSupport.UnsafeExternalRef = .fromOpaque(a_b_c_E_C())
        public var description: Swift.String {
            get {
                switch self {
                case .A: "A"
                case .B: "B"
                case .C: "C"
                default: fatalError()
                }
            }
        }
        public var rawValue: Swift.Int32 {
            get {
                switch self {
                case .A: 0
                case .B: 1
                case .C: 2
                default: fatalError()
                }
            }
        }
        public init?(
            _ description: Swift.String
        ) {
            switch description {
            case "A": self = .A
            case "B": self = .B
            case "C": self = .C
            default: return nil
            }
        }
        public init?(
            rawValue: Swift.Int32
        ) {
            guard 0..<3 ~= rawValue else { return nil }
            self = E.allCases[Int(rawValue)]
        }
        public init(
            __externalRCRefUnsafe: Swift.UnsafeMutableRawPointer,
            options: KotlinRuntime.KotlinBaseConstructionOptions
        ) {
            defer { KotlinRuntimeSupport.UnsafeExternalRef.fromOpaque(__externalRCRefUnsafe).releaseAndDispose() }
            switch a_b_c_E_ordinal(__externalRCRefUnsafe) {
            case 0: self = .A
            case 1: self = .B
            case 2: self = .C
            default: fatalError()
            }
        }
        public func __externalRCRef() -> Swift.UnsafeMutableRawPointer {
            return switch self {
            case .A: Self.__externalRCRef_A.toOpaque()
            case .B: Self.__externalRCRef_B.toOpaque()
            case .C: Self.__externalRCRef_C.toOpaque()
            default: fatalError()
            }
        }
    }
}
// Can't export foo: inline functions with reified type parameters are not supported yet.
// Can't export foo: inline functions with reified type parameters are not supported yet.
// Can't export a.b.c.E.values: companion blocks and extensions are not supported yet.
// Can't export a.b.c.E.values: companion blocks and extensions are not supported yet.

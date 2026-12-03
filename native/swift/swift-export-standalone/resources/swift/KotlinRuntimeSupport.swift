@_implementationOnly import KotlinRuntimeSupportBridge
import Foundation
import KotlinRuntime

public struct KotlinError: Error & CustomStringConvertible {
    public var wrapped: KotlinRuntime.KotlinBase

    public init(wrapped: KotlinRuntime.KotlinBase) {
        self.wrapped = wrapped
    }

    public var description: String {
        return __root____getExceptionMessage__TypesOfArguments__ExportedKotlinPackages_kotlin_Exception__(self.wrapped.__externalRCRef())
            ?? "KotlinException(\(self.wrapped.description))"
    }
}

package func kotlinThrowableRCRef(for error: any Error) -> UnsafeMutableRawPointer {
    if let kotlinBase = error as? KotlinRuntime.KotlinBase, let throwableRef = SwiftError_retainedThrowableRef(kotlinBase.__externalRCRef()) {
        return throwableRef
    }

    if let kotlinError = error as? KotlinError,
       let throwableRef = SwiftError_retainedThrowableRef(kotlinError.wrapped.__externalRCRef()) {
        return throwableRef
    }
    let errorObject = error as AnyObject
    return SwiftError_create(Unmanaged.passUnretained(errorObject).toOpaque())
}

package func raiseKotlinError(_ outError: UnsafeMutableRawPointer?) throws {
    guard let outError = outError else { return }
    if let boxedError = SwiftError_unwrapBoxOrNull(outError) {
        let swiftError = Unmanaged<AnyObject>.fromOpaque(boxedError).takeUnretainedValue() as! any Error
        KotlinBridgeable_disposeRef(outError)
        throw swiftError
    }
    let wrapper = KotlinRuntime.KotlinBase.__createClassWrapper(externalRCRef: outError)
    throw (wrapper as? any Error) ?? KotlinError(wrapped: wrapper)
}

package func swiftError(fromKotlinThrowable wrapper: KotlinRuntime.KotlinBase) -> any Error {
    if let boxedError = SwiftError_unwrapBoxOrNull(wrapper.__externalRCRef()) {
        return Unmanaged<AnyObject>.fromOpaque(boxedError).takeUnretainedValue() as! any Error
    }
    return (wrapper as? any Error) ?? KotlinError(wrapped: wrapper)
}

public protocol SealedType {
    associatedtype T
    var value: T { get }
}

public protocol _KotlinBridgeable {
    init(__externalRCRefUnsafe: UnsafeMutableRawPointer, options: KotlinBaseConstructionOptions)
    func __externalRCRef() -> UnsafeMutableRawPointer
}

public class _KotlinExistentialPenBox: KotlinBase {

}

public class _KotlinExistential<Wrapped>: _KotlinExistentialPenBox {

}

extension KotlinBase : _KotlinBridgeable {
}

// MARK: - _KotlinBridgeable conformances for primitive types

extension Swift.Int8: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Int8_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Int8_box(self)
    }
}

extension Swift.Int16: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Int16_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Int16_box(self)
    }
}

extension Swift.Int32: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Int32_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Int32_box(self)
    }
}

extension Swift.Int64: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Int64_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Int64_box(self)
    }
}

extension Swift.UInt8: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_UInt8_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_UInt8_box(self)
    }
}

extension Swift.UInt16: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_UInt16_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_UInt16_box(self)
    }
}

extension Swift.UInt32: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_UInt32_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_UInt32_box(self)
    }
}

extension Swift.UInt64: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_UInt64_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_UInt64_box(self)
    }
}

extension Swift.Bool: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Bool_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Bool_box(self)
    }
}

extension Swift.Float: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Float_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Float_box(self)
    }
}

extension Swift.Double: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Double_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Double_box(self)
    }
}

// MARK: - _KotlinBridgeable conformance for String

extension Swift.String: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_String_unbox(ref)
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_String_box(self)
    }
}

// MARK: - _KotlinBridgeable conformance for Never

extension Swift.Never: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = fatalError("Never cannot be instantiated using an externalRCRef")
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        fatalError("Never does not have an externalRCRef")
    }
}

// MARK: - _KotlinBridgeable conformances for collection types

extension Swift.Array: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Array_unbox(ref) as! [Element]
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Array_box(self)
    }
}

extension Swift.Set: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Set_unbox(ref) as! Set<Element>
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Set_box(self)
    }
}

extension Swift.Dictionary: KotlinRuntimeSupport._KotlinBridgeable {
    public init(__externalRCRefUnsafe ref: UnsafeMutableRawPointer, options: KotlinRuntime.KotlinBaseConstructionOptions) {
        self = KotlinBridgeable_Dictionary_unbox(ref) as! [Key: Value]
    }
    public func __externalRCRef() -> UnsafeMutableRawPointer {
        return KotlinBridgeable_Dictionary_box(self)
    }
}

// MARK: - __createBridgeable: unwraps bridgeable types from externalRCRef

package func _kotlinAllocInstanceForSwiftSubclass(_ metaobject: Swift.AnyClass) -> Swift.UnsafeMutableRawPointer {
    return Kotlin_SwiftExport_allocInstanceForSwiftSubclass(metaobject)
}

extension KotlinBase {
    package static func __createBridgeable<T>(externalRCRef ref: UnsafeMutableRawPointer, conformsTo type: T.Type) -> any _KotlinBridgeable {
        __createBridgeable(externalRCRef: ref, conformsTo: { wrapperClass in wrapperClass is T })
    }

    package static func __createBridgeable(externalRCRef ref: UnsafeMutableRawPointer, conformsTo: ((AnyClass?) -> Bool)? = nil) -> any _KotlinBridgeable {
        let tag = KotlinBridgeable_getTypeTag(ref)
        switch tag {
        case 1:  let v = KotlinBridgeable_String_unbox(ref);                             KotlinBridgeable_disposeRef(ref); return v
        case 2:  let v = KotlinBridgeable_Int8_unbox(ref);                               KotlinBridgeable_disposeRef(ref); return v
        case 3:  let v = KotlinBridgeable_Int16_unbox(ref);                              KotlinBridgeable_disposeRef(ref); return v
        case 4:  let v = KotlinBridgeable_Int32_unbox(ref);                              KotlinBridgeable_disposeRef(ref); return v
        case 5:  let v = KotlinBridgeable_Int64_unbox(ref);                              KotlinBridgeable_disposeRef(ref); return v
        case 6:  let v = KotlinBridgeable_UInt8_unbox(ref);                              KotlinBridgeable_disposeRef(ref); return v
        case 7:  let v = KotlinBridgeable_UInt16_unbox(ref);                             KotlinBridgeable_disposeRef(ref); return v
        case 8:  let v = KotlinBridgeable_UInt32_unbox(ref);                             KotlinBridgeable_disposeRef(ref); return v
        case 9:  let v = KotlinBridgeable_UInt64_unbox(ref);                             KotlinBridgeable_disposeRef(ref); return v
        case 10: let v = KotlinBridgeable_Bool_unbox(ref);                               KotlinBridgeable_disposeRef(ref); return v
        case 11: let v = KotlinBridgeable_Float_unbox(ref);                              KotlinBridgeable_disposeRef(ref); return v
        case 12: let v = KotlinBridgeable_Double_unbox(ref);                             KotlinBridgeable_disposeRef(ref); return v
        case 13: let v: [Any] = KotlinBridgeable_Array_unbox(ref) as! [Any];             KotlinBridgeable_disposeRef(ref); return v
        case 14: let v = KotlinBridgeable_Set_unbox(ref) as! Set<AnyHashable>;           KotlinBridgeable_disposeRef(ref); return v
        case 15: let v = KotlinBridgeable_Dictionary_unbox(ref) as! [AnyHashable: Any];  KotlinBridgeable_disposeRef(ref); return v
        case 16: let v = KotlinBridgeable_Char_unbox(ref);                               KotlinBridgeable_disposeRef(ref); return v
        default: return __createProtocolWrapper(externalRCRef: ref, conformsTo: conformsTo)
        }
    }

    package static func __createProtocolWrapper<T>(externalRCRef ref: UnsafeMutableRawPointer, conformsTo type: T.Type) -> KotlinBase {
        return __createProtocolWrapper(externalRCRef: ref, conformsTo: { wrapperClass in wrapperClass is T })
    }
}

extension NSObject {
    // FIXME: swap to @expose(C) when it's available or consider using @expose(Cxx)
    @objc(_Kotlin_SwiftExport_wrapIntoExistential:)
    private static func _kotlinGetExistentialType(markerType: AnyObject.Type) -> KotlinBase.Type {
        func wrap<T>(_ cls: T.Type) -> KotlinBase.Type {
            _KotlinExistential<T>.self
        }

        func openAndWrap(_ markerType: AnyObject.Type) -> KotlinBase.Type {
            return _openExistential(markerType, do: wrap)
        }

        return openAndWrap(markerType)
    }
}

// MARK: - Link anchor

/// Anchor that keeps this compilation unit in the linked image. Without it this module gets stripped.
/// Declared `package` so the symbol stays external: an internal one is hidden in a Release build
/// (Debug gets `-enable-testing`), and SwiftPM's `ld -r` merge then makes it local, so the Kotlin
/// binary's reference to it does not link (KT-90738).
@_cdecl("KotlinRuntimeSupport_linkAnchor")
package func _kotlinRuntimeSupportLinkAnchor() {}

// MARK: - Collections

public protocol CollectionIterator<Element> : Swift.IteratorProtocol {
    func hasNext() -> Bool
    func _next() -> Element
}

public extension CollectionIterator {
    func next() -> Element? {
        guard hasNext() else { return .none }
        return .some(_next())
    }
}

public protocol Collection<Element> : Swift.Sequence { }

/// A `SubSequence` of a `List`.
///
/// # Conformance to MutableCollection
/// A `ListSubSequence` always conforms to `MutableCollection`, however the behaviour of mutating actions depends on the `List` type:
/// - `MutableList`: mutations are reflected in the `MutableList`
/// - `List`: mutations are **not** reflected in the `List`, but only in this `SubSequence`
public struct ListSubSequence<Element> : Swift.RandomAccessCollection, Swift.MutableCollection {
    public typealias Index = Int32
    public typealias SubSequence = ListSubSequence<Element>

    internal var subList: KotlinRuntime.KotlinBase
    private let conformsTo: ((AnyClass?) -> Bool)

    public var startIndex: Int32
    public var endIndex: Int32

    internal init(
        subList: KotlinRuntime.KotlinBase,
        conformsTo: @escaping ((AnyClass?) -> Bool),
        bounds: Range<Int32>
    ) {
        self.subList = subList
        self.conformsTo = conformsTo
        self.startIndex = bounds.lowerBound
        self.endIndex = bounds.upperBound
    }

    public subscript(position: Index) -> Element {
        get {
            let index = position - startIndex
            return _kotlin_swift_List_get(subList.__externalRCRef(), index).flatMap {
                KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: $0, conformsTo: conformsTo)
            } as! Element
        }
        mutating set {
            let index = position - startIndex
            let element = newValue as! (any KotlinRuntimeSupport._KotlinBridgeable)?
            let externalRCRef = _kotlin_swift_SubList_set(subList.__externalRCRef(), index, element?.__externalRCRef())
            self.subList = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: externalRCRef, conformsTo: nil)
        }
    }

    public subscript(bounds: Range<Int32>) -> ListSubSequence<Element> {
        get {
            let fromIndex = bounds.lowerBound - startIndex
            let toIndex = bounds.upperBound - startIndex
            let externalRCRef = _kotlin_swift_List_subList(subList.__externalRCRef(), fromIndex, toIndex)
            let subList = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: externalRCRef, conformsTo: nil)
            return ListSubSequence(subList: subList, conformsTo: conformsTo, bounds: bounds)
        }
        mutating set {
            precondition(newValue.count == (bounds.upperBound - bounds.lowerBound))
            let index = bounds.lowerBound - startIndex
            let externalRCRef = _kotlin_swift_SubList_setAll(subList.__externalRCRef(), index, newValue.subList.__externalRCRef())
            self.subList = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: externalRCRef, conformsTo: nil)
        }
    }
}

public protocol List<Element> : Collection, Swift.RandomAccessCollection where Index == Int32, SubSequence == ListSubSequence<Element> {
    var size: Int32 { get }
    func _get(index: Int32) -> Element
}

public extension List {
    var startIndex: Int32 { 0 }
    var endIndex: Int32 { size }
}

public struct AnyList<Element> : Swift.RandomAccessCollection {

    public typealias Index = Int32
    public typealias SubSequence = ListSubSequence<Element>

    public let base: any List<Element>

    internal init(_ base: any List<Element>) {
        self.base = base
    }

    public var startIndex: Int32 { base.startIndex }
    public var endIndex: Int32 { base.endIndex }
    public subscript(position: Int32) -> Element { base[position] }
    public subscript(bounds: Range<Int32>) -> ListSubSequence<Element> { base[bounds] }
}

public extension List {
    func reversed() -> ReversedCollection<AnyList<Element>> {
        AnyList(self).reversed()
    }
}

public protocol MutableList<Element> : List, Swift.MutableCollection {
    func _set(index: Int32, element: Element) -> Element
    override subscript(position: Int32) -> Element { get nonmutating set }
    override subscript(bounds: Range<Int32>) -> ListSubSequence<Element> { get nonmutating set }
}

public struct CollectionIteratorImpl<Element> : CollectionIterator {
    private let iterator: KotlinRuntime.KotlinBase
    private let conformsTo: ((AnyClass?) -> Bool)

    package init(
        collection: KotlinRuntime.KotlinBase,
        conformsTo: @escaping ((AnyClass?) -> Bool)
    ) {
        let externalRCRef = _kotlin_swift_Collection_iterator(collection.__externalRCRef())
        self.iterator = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: externalRCRef, conformsTo: nil)
        self.conformsTo = conformsTo
    }

    public func hasNext() -> Bool {
        _kotlin_swift_Iterator_hasNext(iterator.__externalRCRef())
    }

    public func _next() -> Element {
        return _kotlin_swift_Iterator_next(iterator.__externalRCRef()).flatMap {
            KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: $0, conformsTo: conformsTo)
        } as! Element
    }
}

public protocol TypedCollection<Element> : Collection {
    var __rawCollection: KotlinRuntime.KotlinBase { get }
    var __conformsTo: ((AnyClass?) -> Bool) { get }
}

public extension TypedCollection {
    func makeIterator() -> CollectionIteratorImpl<Element> {
        return CollectionIteratorImpl(collection: __rawCollection, conformsTo: __conformsTo)
    }
}

public protocol TypedList<Element> : List, TypedCollection {
    associatedtype Iterator = IndexingIterator<Self>
}

public extension TypedList {
    var size: Int32 {
        _kotlin_swift_List_size_get(__rawCollection.__externalRCRef())
    }

    func _get(index: Int32) -> Element {
        let element = _kotlin_swift_List_get(__rawCollection.__externalRCRef(), index)
        return element.flatMap {
            KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: $0, conformsTo: __conformsTo)
        } as! Element
    }

    // TODO: move this default implementation back to the List extension once the Swift compiler bug is fixed KT-92781
    // https://github.com/swiftlang/swift/issues/90406
    subscript(position: Int32) -> Element {
       self._get(index: position)
    }

    subscript(bounds: Range<Int32>) -> ListSubSequence<Element> {
        let externalRCRef = _kotlin_swift_List_subList(__rawCollection.__externalRCRef(), bounds.lowerBound, bounds.upperBound)
        let subList = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: externalRCRef, conformsTo: nil)
        return ListSubSequence(subList: subList, conformsTo: __conformsTo, bounds: bounds)
    }
}

public protocol TypedMutableList<Element> : TypedList, MutableList { }

public extension TypedMutableList {
    func _set(index: Int32, element: Element) -> Element {
        let element = element as! (any KotlinRuntimeSupport._KotlinBridgeable)?
        let result = _kotlin_swift_MutableList_set(__rawCollection.__externalRCRef(), index, element?.__externalRCRef())
        return result.flatMap {
            KotlinRuntime.KotlinBase.__createBridgeable(externalRCRef: $0, conformsTo: __conformsTo)
        } as! Element
    }

    // TODO: move this default implementation back to the MutableList extension once the Swift compiler bug is fixed KT-92781
    // https://github.com/swiftlang/swift/issues/90406
    subscript(position: Int32) -> Element {
        get { self._get(index: position) }
        nonmutating set { self._set(index: position, element: newValue) }
    }

    subscript(bounds: Range<Int32>) -> ListSubSequence<Element> {
        get {
            let externalRCRef = _kotlin_swift_List_subList(__rawCollection.__externalRCRef(), bounds.lowerBound, bounds.upperBound)
            let subList = KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: externalRCRef, conformsTo: nil)
            return ListSubSequence(subList: subList, conformsTo: __conformsTo, bounds: bounds)
        }
        nonmutating set {
            precondition(newValue.count == (bounds.upperBound - bounds.lowerBound))
            _kotlin_swift_SubList_setAll(__rawCollection.__externalRCRef(), bounds.lowerBound, newValue.subList.__externalRCRef())
        }
    }
}

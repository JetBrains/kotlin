import Foundation
import KotlinRuntime
import KotlinStdlib
import DynamicWrappers
import Testing

private func sameClass(_ lhs: AnyClass?, _ rhs: AnyClass?) -> Bool {
    lhs.map(ObjectIdentifier.init) == rhs.map(ObjectIdentifier.init)
}

private func isDynamicWrapper(_ cls: AnyClass) -> Bool {
    String(reflecting: cls).hasPrefix("KotlinDynamicWrappers.")
}

/// Sets `deallocated` when the object it's attached to goes away, which can only happen in its `dealloc`.
private final class DeallocationWitness {
    private let onDeinit: () -> Void
    init(_ onDeinit: @escaping () -> Void) { self.onDeinit = onDeinit }
    deinit { onDeinit() }
}

private var deallocationWitnessKey: UInt8 = 0

/// A Swift subclass next to the classes the runtime makes: its members still reach Kotlin the way they did.
private final class SwiftCallback: Callback {
    override func onEvent() -> String { "swift event" }
    override var priority: Int32 { 9 }
}

private final class WeakBox {
    weak var value: Base?
    init(_ value: Base) { self.value = value }
}

private final class Collector: @unchecked Sendable {
    private let lock = NSLock()
    private(set) var classes: Set<ObjectIdentifier> = []
    private(set) var tags: Set<String> = []

    func add(_ object: Base) {
        let cls = ObjectIdentifier(type(of: object))
        let tag = object.tag()
        lock.lock()
        classes.insert(cls)
        tags.insert(tag)
        lock.unlock()
    }
}

// A hidden Kotlin class gets a Swift class made at runtime, inheriting the wrapper of its Kotlin superclass.
// Every case that tracks an object checks both directions of the ownership balance: the Kotlin object stays alive while
// only Swift references it, and is collected once Swift drops it.
@Suite(.serialized)
struct DynamicWrapperTests {
    @Test
    func hiddenClassGetsASubclassOfItsSuperclassWrapper() throws {
        let hidden = makeHidden()
        let cls: AnyClass = type(of: hidden)
        try #require(isDynamicWrapper(cls))
        #expect(String(reflecting: cls) == "KotlinDynamicWrappers.Hidden")
        #expect(sameClass(class_getSuperclass(cls), Base.self))
        #expect(hidden.tag() == "Hidden")
    }

    @Test
    func wrappersMirrorTheHiddenHierarchy() throws {
        let child = makeHiddenChild()
        let parent = makeHidden()
        try #require(isDynamicWrapper(type(of: child)))
        #expect(sameClass(class_getSuperclass(type(of: child)), type(of: parent)))
        #expect(sameClass(class_getSuperclass(type(of: parent)), Base.self))
        #expect(child.tag() == "HiddenChild")
    }

    @Test
    func wrapperInheritsTheClosestExportedClass() throws {
        let hidden = makeHiddenUnderMiddle()
        try #require(isDynamicWrapper(type(of: hidden)))
        #expect(sameClass(class_getSuperclass(type(of: hidden)), Middle.self))
        let base: Base = hidden
        #expect(base is Middle)
        #expect(base.tag() == "HiddenUnderMiddle")
    }

    @Test
    func hiddenClassWithOnlyAnyAboveKeepsTheExistential() {
        let root = makeHiddenRoot()
        let cls: AnyClass = type(of: root as AnyObject)
        #expect(!isDynamicWrapper(cls))
        #expect(String(reflecting: cls).hasPrefix("KotlinRuntimeSupport._KotlinExistential<"))
        // The existential is still the object's one wrapper.
        #expect(sameClass(type(of: makeHiddenRoot() as AnyObject), cls))
    }

    // Before, a hidden object crossing as `Any` got an existential wrapper, which no exported class matches.
    @Test
    func objectCrossingAsAnyUpcastsToItsExportedSuperclass() throws {
        let any = makeHiddenAsAny()
        let base = try #require(any as? Base)
        #expect(isDynamicWrapper(type(of: base)))
        #expect(base.tag() == "Hidden")
    }

    // The class and the protocol positions pick the same class, so the object keeps one wrapper.
    @Test
    func objectKeepsOneWrapperAcrossPositions() throws {
        holdHidden()
        defer { dropHeld() }
        let first = heldAsBase()
        try #require(isDynamicWrapper(type(of: first)))
        #expect(heldAsBase() === first)
        #expect((heldAsAny() as AnyObject) === first)
        #expect(identity(base: first) === first)
        #expect(isHeld(base: first))
    }

    @Test
    func objectReturnedFromKotlinIsReleased() throws {
        try autoreleasepool {
            let hidden = makeHidden()
            try #require(isDynamicWrapper(type(of: hidden)))
            try withExtendedLifetime(hidden) { try #require(isTrackedAlive()) }
        }
        try #require(!isTrackedAlive())
    }

    // The second and later returns substitute the cached wrapper for the freshly allocated one.
    @Test
    func objectReturnedRepeatedlyIsReleased() throws {
        try autoreleasepool {
            holdHidden()
            let first = heldAsBase()
            for _ in 0..<100 {
                try #require(heldAsBase() === first)
                try #require((heldAsAny() as AnyObject) === first)
            }
            dropHeld()
            try withExtendedLifetime(first) { try #require(isTrackedAlive()) }
        }
        try #require(!isTrackedAlive())
    }

    @Test
    func objectPassedBackToKotlinIsReleased() throws {
        try autoreleasepool {
            let hidden = makeHidden()
            try #require(isDynamicWrapper(type(of: hidden)))
            for _ in 0..<100 {
                try #require(identity(base: hidden) === hidden)
            }
            try withExtendedLifetime(hidden) { try #require(isTrackedAlive()) }
        }
        try #require(!isTrackedAlive())
    }

    @Test
    func weakReferenceFollowsTheKotlinObject() throws {
        var box: WeakBox?
        try autoreleasepool {
            let hidden = makeHidden()
            try #require(isDynamicWrapper(type(of: hidden)))
            box = WeakBox(hidden)
            try #require(box?.value === hidden)
            try withExtendedLifetime(hidden) { try #require(isTrackedAlive()) }
        }
        try #require(!isTrackedAlive())
        #expect(box?.value == nil)
    }

    @Test
    func weakReferenceToAHeldObjectStaysValid() throws {
        holdHidden()
        defer { dropHeld() }
        var box: WeakBox?
        try autoreleasepool {
            let hidden = heldAsBase()
            try #require(isDynamicWrapper(type(of: hidden)))
            box = WeakBox(hidden)
        }
        // Only Kotlin references the object now, and the wrapper stays its associated object.
        try #require(isTrackedAlive())
        let loaded = try #require(box?.value)
        #expect(isDynamicWrapper(type(of: loaded)))
        #expect(loaded === heldAsBase())
        #expect(loaded.tag() == "Hidden")
    }

    @Test
    func wrapperIsDeallocatedWithTheKotlinObject() throws {
        var deallocated = false
        try autoreleasepool {
            let hidden = makeHidden()
            try #require(isDynamicWrapper(type(of: hidden)))
            objc_setAssociatedObject(
                hidden, &deallocationWitnessKey, DeallocationWitness { deallocated = true }, .OBJC_ASSOCIATION_RETAIN
            )
            try withExtendedLifetime(hidden) { try #require(isTrackedAlive()) }
        }
        try #require(!isTrackedAlive())
        #expect(deallocated)
    }

    // Before, a hidden object crossing as its exported class didn't conform to the interfaces only it implements.
    @Test
    func classPositionCastsToInterfacesTheHiddenClassAdds() throws {
        let speaker = makeHiddenGreeter()
        try #require(isDynamicWrapper(type(of: speaker)))
        let greeter = try #require(speaker as? any Greeter)
        #expect(greeter.greet(name: "Swift") == "Hello, Swift")
        let loud = try #require(speaker as? any LoudGreeter)
        #expect(loud.shout(name: "Swift") == "HELLO, SWIFT!")
        // Each `P` refines its Objective-C `_P`, which the class adopts too.
        #expect(speaker is any _Greeter)
        #expect(speaker is any _LoudGreeter)
        // Inherited from `Speaker`'s wrapper.
        #expect((speaker as any Named).name == "speaker")
    }

    // Before, a hidden object crossing as an interface got an existential, which no exported class matches.
    @Test
    func protocolPositionUpcastsToTheExportedSuperclass() throws {
        let greeter = makeGreeter()
        try #require(isDynamicWrapper(type(of: greeter as AnyObject)))
        let speaker = try #require(greeter as? Speaker)
        #expect(speaker.name == "speaker")
        #expect(greeter is any LoudGreeter)
    }

    @Test
    func propertiesWorkThroughTheBorrowedConformance() {
        let greeter = makeGreeter()
        #expect(greeter.greeting == "Hello")
        #expect(greeter.volume == 1)
        greeter.volume = 3
        #expect(greeter.volume == 3)
        #expect(volumeOf(greeter: greeter) == 3)

        let loud = makeLoudGreeter()
        loud.volume = 2
        #expect(loud.shout(name: "a") == "HELLO, A!!")
    }

    @Test
    func refinedProtocolReachesItsBaseRequirements() {
        let greeter: any Greeter = makeLoudGreeter()
        #expect(greeter.greet(name: "x") == "Hello, x")
    }

    @Test
    func borrowedConformanceCrossesBackToKotlin() {
        #expect(greetThroughKotlin(greeter: makeGreeter(), name: "K") == "Hello, K")
    }

    @Test
    func objectKeepsOneWrapperAcrossClassAndProtocolPositions() throws {
        holdGreeter()
        defer { dropGreeter() }
        let greeter = heldGreeterAsGreeter()
        try #require(isDynamicWrapper(type(of: greeter as AnyObject)))
        #expect((greeter as AnyObject) === heldGreeterAsSpeaker())
        #expect((heldGreeterAsGreeter() as AnyObject) === (greeter as AnyObject))
    }

    @Test
    func anonymousClassGetsAWrapperToo() throws {
        let greeter = makeAnonymousGreeter()
        let cls: AnyClass = type(of: greeter as AnyObject)
        try #require(isDynamicWrapper(cls))
        #expect(sameClass(class_getSuperclass(cls), Speaker.self))
        #expect(greeter.greet(name: "a") == "Hi, a")
    }

    @Test
    func localClassesGetWrappersOfTheirOwn() throws {
        let local = makeLocal()
        let otherLocal = makeOtherLocal()
        try #require(isDynamicWrapper(type(of: local)))
        try #require(isDynamicWrapper(type(of: otherLocal)))
        #expect(!sameClass(type(of: local), type(of: otherLocal)))
        #expect(sameClass(class_getSuperclass(type(of: local)), Base.self))
        #expect(sameClass(class_getSuperclass(type(of: otherLocal)), Base.self))
        #expect(local.tag() == "Local in makeLocal")
        #expect(otherLocal.tag() == "Local in makeOtherLocal")
    }

    // The class made second can't have the name the first one took, so its name gets a suffix.
    @Test
    func classesWithClashingNamesGetWrappersOfTheirOwn() throws {
        let first = makeTwinName()
        let second = makeNestedTwinName()
        try #require(isDynamicWrapper(type(of: first)))
        try #require(isDynamicWrapper(type(of: second)))
        #expect(String(reflecting: type(of: first)) == "KotlinDynamicWrappers.Twin_Name")
        #expect(String(reflecting: type(of: second)).hasPrefix("KotlinDynamicWrappers.Twin_Name_"))
        #expect(sameClass(class_getSuperclass(type(of: second)), Base.self))
        #expect(first.tag() == "Twin_Name")
        #expect(second.tag() == "Twin.Name")
    }

    @Test
    func enumEntriesGetWrappersUnderKotlinEnum() throws {
        let square = squareAsShape()
        let circle = circleAsShape()
        let squareClass: AnyClass = type(of: square as AnyObject)
        let circleClass: AnyClass = type(of: circle as AnyObject)
        try #require(isDynamicWrapper(squareClass))
        try #require(isDynamicWrapper(circleClass))
        // `CIRCLE` is a `Figure` itself, and `SQUARE`, with a body, a hidden subclass of it.
        #expect(sameClass(class_getSuperclass(squareClass), circleClass))
        #expect(sameClass(class_getSuperclass(circleClass), ExportedKotlinPackages.kotlin.Enum.self))
        #expect(square.corners() == 4)
        #expect(circle.corners() == 0)
        #expect((squareAsEnum() as AnyObject) === (square as AnyObject))
    }

    @Test
    func hiddenInheritorOfASealedInterfaceIsUnknown() throws {
        let token = makeHiddenToken()
        try #require(isDynamicWrapper(type(of: token as AnyObject)))
        #expect(token.text() == "hidden")
        #expect(token is Base)
        switch token.sealedType() {
        case .unknown(let unknown):
            #expect((unknown.value as AnyObject) === (token as AnyObject))
        default:
            Issue.record("A hidden inheritor must be .unknown")
        }
    }

    @Test
    func clashingAndDiamondMembersAllWork() throws {
        let left = makeLeft()
        try #require(isDynamicWrapper(type(of: left as AnyObject)))
        #expect(left.side() == "both")
        let right = try #require(left as? any Right)
        #expect(right.side() == "both")
        let topLeft = try #require(left as? any TopLeft)
        let topRight = try #require(left as? any TopRight)
        #expect(topLeft.top() == "top")
        #expect(topRight.top() == "top")
        #expect((left as? any Top)?.top() == "top")
    }

    // Without the `Self.__kotlinIsDynamicWrapper` clause, these took the `else` branch of the generated members: the
    // abstract ones trapped, and the ones with a body ran the exported class's implementation instead of the override.
    @Test
    func abstractMembersReachTheHiddenOverride() throws {
        let callback = makeHiddenCallback()
        try #require(isDynamicWrapper(type(of: callback)))
        #expect(callback.onEvent() == "hidden event")
        #expect(callback.priority == 7)
    }

    @Test
    func membersWithABodyReachTheHiddenOverride() throws {
        let callback = makeHiddenCallback()
        try #require(isDynamicWrapper(type(of: callback)))
        #expect(callback.describe() == "HiddenCallback")
        #expect(callback.label == "hidden")
        #expect(makeHidden().kind() == "hidden kind")
        #expect(makeHiddenChild().kind() == "hidden kind")
    }

    @Test
    func inheritedMembersRunTheClosestKotlinImplementation() throws {
        let child = makeHiddenCallbackChild()
        try #require(isDynamicWrapper(type(of: child)))
        #expect(child.onEvent() == "child event")
        #expect(child.priority == 1)
        #expect(child.describe() == "Callback")
        #expect(child.label == "callback")
    }

    @Test
    func anonymousSubclassReachesItsOverrides() throws {
        let callback = makeAnonymousCallback()
        try #require(isDynamicWrapper(type(of: callback)))
        #expect(callback.onEvent() == "anonymous event")
        #expect(callback.priority == 3)
        #expect(callback.describe() == "Callback")
    }

    @Test
    func swiftSubclassStillCallsKotlinDirectly() {
        let callback = SwiftCallback()
        #expect(!isDynamicWrapper(type(of: callback)))
        #expect(callback.onEvent() == "swift event")
        #expect(callback.describe() == "Callback")
        #expect(callback.label == "callback")
        #expect(eventThroughKotlin(callback: callback) == "swift event")
        #expect(eventThroughKotlin(callback: makeHiddenCallback()) == "hidden event")
    }

    @Test
    func concurrentFirstCrossingsAgreeOnTheClass() throws {
        let collector = Collector()
        DispatchQueue.concurrentPerform(iterations: 16) { _ in
            collector.add(makeHiddenRacer())
        }
        try #require(collector.classes.count == 1)
        #expect(isDynamicWrapper(type(of: makeHiddenRacer())))
        #expect(collector.classes.first == ObjectIdentifier(type(of: makeHiddenRacer())))
        #expect(collector.tags == ["HiddenRacer"])
    }
}

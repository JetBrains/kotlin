import Main
import KotlinRuntime
import KotlinRuntimeSupport
import Testing
import Foundation

@Test
@MainActor
func testRegular() async {
    let expected: [Elem] = [Element1.shared, Element2.shared, Element3.shared]

    let task = Task<[Elem], any Error>.detached {
        var actual: [Elem] = []
        for try await element in testRegular().asAsyncSequence() {
            actual.append(element)
        }
        return actual
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect(actual == .success(expected))
}

@Test
@MainActor
func testNullable() async {
    let expected: [Elem?] = [Element1.shared, nil, Element2.shared, nil, Element3.shared]

    let task = Task<[Elem?], any Error>.detached {
        var actual: [Elem?] = []
        for try await element in testNullable().asAsyncSequence() {
            actual.append(element)
        }
        return actual
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect(actual == .success(expected))
}

@Test
@MainActor
func testString() async {
    let expected: [String] = ["hello", "any", "world"]

    let task = Task<[String], any Error>.detached {
        var actual: [String] = []
        for try await element in testString().asAsyncSequence() {
            actual.append(element)
        }
        return actual
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect(actual == .success(expected))
}

@Test
@MainActor
func testList() async {
    let expected: [[Int32]] = [[1], [2], [3]]

    let task = Task<[[Int32]], any Error>.detached {
        var actual: [[Int32]] = []
        for try await element in testList().asAsyncSequence() {
            actual.append(element)
        }
        return actual
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect(actual == .success(expected))
}

@Test
@MainActor
func testPrimitive() async {
    let expected: [UInt32] = [1, 2, 3]

    let task = Task<[UInt32], any Error>.detached {
        var actual: [UInt32] = []
        for try await element in testPrimitive().asAsyncSequence() {
            actual.append(element)
        }
        return actual
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect(actual == .success(expected))
}

@Test
@MainActor
func testEmpty() async {
    let task = Task<Void, any Error>.detached {
        for try await _ in testEmpty().asAsyncSequence() {
            throw CancellationError()
        }
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect(actual == .success(()))
}

@Test
@MainActor
func testUnit() async {
    let task = Task<[(any _KotlinBridgeable)?], any Error>.detached {
        var actual: [(any _KotlinBridgeable)?] = []
        for try await element in testUnit().asAsyncSequence() {
            actual.append(element)
        }
        return actual
    }

    let actual = try! await task.result.get()

    #expect(!task.isCancelled)
    #expect(actual.count == 3)
    #expect(actual[0] != nil)
    #expect(actual[1] == nil)
    #expect(actual[2] != nil)
}

@Test
@MainActor
func testFailing() async {
    let task = Task<Void, any Error>.detached {
        var iterator = testFailing().asAsyncSequence().makeAsyncIterator()
        let first = try await iterator.next()
        #expect(first == Element1.shared)
        let second = try await iterator.next()
        #expect(second == Element2.shared)
        _ = try await iterator.next()
    }

    let actual = await task.result

    #expect(!task.isCancelled)
    #expect { try actual.get() } throws: { error in
        String(describing: error).contains("Flow has Failed")
    }
}

@Test
@MainActor
func testDiscarding() async {
    let discardingImmediately = Task<Void, any Error>.detached {
        var _ = testDiscarding().asAsyncSequence().makeAsyncIterator()
    }
    let discardingImmediatelyResult = await discardingImmediately.result
    #expect(!discardingImmediately.isCancelled)
    #expect(discardingImmediatelyResult == .success(()))

    let discardingAtEnd = Task<Void, any Error>.detached {
        var iterator = testDiscarding().asAsyncSequence().makeAsyncIterator()
        let first = try await iterator.next()
        #expect(first == Element1.shared)
        let second = try await iterator.next()
        #expect(second == Element2.shared)
        let third = try await iterator.next()
        #expect(third == Element3.shared)
    }
    let discardingAtEndResult = await discardingAtEnd.result
    #expect(!discardingAtEnd.isCancelled)
    #expect(discardingAtEndResult == .success(()))

    let discardingMidway = Task<Void, any Error>.detached {
        var iterator = testDiscarding().asAsyncSequence().makeAsyncIterator()
        let first = try await iterator.next()
        #expect(first == Element1.shared)
    }
    let discardingMidwayResult = await discardingMidway.result
    #expect(!discardingMidway.isCancelled)
    #expect(discardingMidwayResult == .success(()))
}

@Test
@MainActor
func testStateFlow() async {
    let expected: [Elem] = [Element1.shared, Element2.shared, Element3.shared]

    let subject = CurrentSubject()
    #expect(subject.stateFlow.value == expected.first)

    let collectTask = Task<[Elem], any Error>.detached {
        var actual: [Elem] = []
        var i = 0;
        for try await element in subject.stateFlow.asAsyncSequence() {
            actual.append(element)
            i += 1
            guard i < 3 else { break }
        }
        return actual
    }

    let emitTask = Task<(), any Error>.detached {
        subject.mutableStateFlow.value = Element1.shared
        try await Task.sleep(nanoseconds: 300_000_000)
        subject.mutableStateFlow.value = Element2.shared
        try await Task.sleep(nanoseconds: 300_000_000)
        subject.mutableStateFlow.value = Element3.shared
    }

    let (emitResult, collectResult) = try await (emitTask.result, collectTask.result)

    #expect(!emitTask.isCancelled)
    #expect(!collectTask.isCancelled)
    #expect(emitResult == .success(()))
    #expect(collectResult == .success(expected))
    #expect(subject.stateFlow.value == expected.last)
}

@Test
@MainActor
func testStateFlowIsMutableStateFlow() async {
    let stateFlow = CurrentSubject().stateFlow
    #expect(stateFlow is KotlinTypedMutableStateFlow<Elem>)
    #expect(stateFlow.wrapped is KotlinMutableStateFlow)
}

@Test
@MainActor
func testCollectMutableStateFlowInKotlin() async {
    let expected: [Elem] = [Element1.shared, Element2.shared, Element3.shared]

    let mutableStateFlow = CurrentSubject().mutableStateFlow

    let collectTask = Task<[Elem], any Error>.detached {
        try await testCollect(flow: mutableStateFlow, count: 3)
    }

    let emitTask = Task<(), any Error>.detached {
        testUpdateValue(flow: mutableStateFlow, value: Element1.shared)
        try await Task.sleep(nanoseconds: 300_000_000)
        testUpdateValue(flow: mutableStateFlow, value: Element2.shared)
        try await Task.sleep(nanoseconds: 300_000_000)
        testUpdateValue(flow: mutableStateFlow, value: Element3.shared)
    }

    let (emitResult, collectResult) = try await (emitTask.result, collectTask.result)

    #expect(!emitTask.isCancelled)
    #expect(!collectTask.isCancelled)
    #expect(emitResult == .success(()))
    #expect(collectResult == .success(expected))
}

@Test
@MainActor
func testSharedFlow() async {
    let expected: [Elem] = [Element1.shared, Element2.shared, Element3.shared]

    let subject = CurrentSubject()

    let collectTask = Task<[Elem], any Error>.detached {
        var actual: [Elem] = []
        var i = 0;
        for try await element in subject.sharedFlow.asAsyncSequence() {
            actual.append(element)
            i += 1
            guard i < 3 else { break }
        }
        return actual
    }

    let emitTask = Task<(), any Error>.detached {
        try await subject.mutableSharedFlow.emit(value: Element1.shared)
        try await Task.sleep(nanoseconds: 300_000_000)
        try await subject.mutableSharedFlow.emit(value: Element2.shared)
        try await Task.sleep(nanoseconds: 300_000_000)
        try await subject.mutableSharedFlow.emit(value: Element3.shared)
    }

    let (emitResult, collectResult) = try await (emitTask.result, collectTask.result)

    #expect(!emitTask.isCancelled)
    #expect(!collectTask.isCancelled)
    #expect(emitResult == .success(()))
    #expect(collectResult == .success(expected))
}

@Test
@MainActor
func testImplicitCancellation() async {
    let trackedFlow = TrackedFlow()
    #expect(trackedFlow.count == 0)

    let collectTask = Task<Void, any Error>.detached {
        let iterator = trackedFlow.flow.asAsyncSequence().makeAsyncIterator()
        let element = try await iterator.next()
        #expect(element == Element1.shared)
        #expect(trackedFlow.count == 1)
    }

    try await collectTask.result
    #expect(!collectTask.isCancelled)
    try! await Task.sleep(nanoseconds: 300_000_000)
    #expect(trackedFlow.count == 0)
}

@Test
@MainActor
func testExplicitCancellation() async {
    let trackedFlow = TrackedFlow()
    #expect(trackedFlow.count == 0)

    let collectTask = Task<Elem?, any Error>.detached {
        let iterator = trackedFlow.flow.asAsyncSequence().makeAsyncIterator()
        let element = try await iterator.next()
        #expect(trackedFlow.count == 1)
        do {
            let _ = try await iterator.next()
        } catch is CancellationError {
            return element
        }
        #expect(Bool(false)) // call to next should be cancelled
        return nil
    }

    let cancelTask = Task<Void, any Error>.detached {
        try! await Task.sleep(nanoseconds: 300_000_000)
        collectTask.cancel()
    }

    let (collectResult, cancelResult) = try await (collectTask.result, cancelTask.result)

    #expect(collectTask.isCancelled)
    #expect(!cancelTask.isCancelled)
    #expect(collectResult == .success(Element1.shared))
    try! await Task.sleep(nanoseconds: 300_000_000)
    #expect(trackedFlow.count == 0)
}

/// `BarClass : FooClass(), Bar` is internal, and `bar` is one seen as a `Bar`. The class the runtime makes for it
/// inherits `FooClass`. With `swiftExportDynamicRuntimeExtensions` off, it's an existential instead, which doesn't.
private func expectBarClassIsFooClass(_ bar: Any?, sourceLocation: SourceLocation = #_sourceLocation) {
#if KOTLIN_DYNAMIC_RUNTIME_EXTENSIONS
    #expect(bar is FooClass, sourceLocation: sourceLocation)
#else
    #expect(!(bar is FooClass), sourceLocation: sourceLocation)
#endif
}

@Test
@MainActor
func testElementUpcasting() async throws {
    let foo: Foo? = try await testBarClassAsFoo().asAsyncSequence().makeAsyncIterator().next()
    #expect(foo != nil)
    #expect(foo is FooClass)
    let bar: Bar? = try await testBarClassAsBar().asAsyncSequence().makeAsyncIterator().next()
    #expect(bar != nil)
    expectBarClassIsFooClass(bar)
    let fooClass: FooClass? = try await testBarClassAsFooClass().asAsyncSequence().makeAsyncIterator().next()
    #expect(fooClass != nil)
}

@Test
@MainActor
func testStateFlowValueUpcasting() async throws {
    let fooStateFlow = try await testBarClassAsFooStateFlow()
    var foo: Foo = fooStateFlow.value
    #expect(foo is FooClass)

    let fooMutableStateFlow = fooStateFlow as! KotlinTypedMutableStateFlow<Foo>
    foo = fooMutableStateFlow.value
    #expect(foo is FooClass)

    let barStateFlow = try await testBarClassAsBarStateFlow()
    var bar: Bar = barStateFlow.value
    expectBarClassIsFooClass(bar)

    let barMutableStateFlow = barStateFlow as! KotlinTypedMutableStateFlow<Bar>
    bar = barMutableStateFlow.value
    expectBarClassIsFooClass(bar)
}

@Test
@MainActor
func testSharedFlowReplayCacheUpcasting() async throws {
    let fooReplayCache: [Foo] = try await testBarClassAsFooStateFlow().replayCache
    #expect(fooReplayCache[0] is FooClass)
    let barReplayCache: [Bar] = try await testBarClassAsBarStateFlow().replayCache
    expectBarClassIsFooClass(barReplayCache[0])
}

func ==<T>(_ lhs: Result<T, any Error>, _ rhs: Result<T, any Error>) -> Bool where T: Equatable {
    switch (lhs, rhs) {
    case (.success(let l), .success(let r)): l == r
    case (.failure(let l), .failure(let r)): (l as any Equatable).equals(r)
    default: false
    }
}

func ==(_ lhs: Result<Void, any Error>, _ rhs: Result<Void, any Error>) -> Bool {
    switch (lhs, rhs) {
    case (.success, .success): true
    case (.failure(let l), .failure(let r)): (l as any Equatable).equals(r)
    default: false
    }
}

extension Equatable {
    func equals(_ other: Any) -> Bool {
        (other as? Self).map {
            self == $0
        } ?? false
    }
}

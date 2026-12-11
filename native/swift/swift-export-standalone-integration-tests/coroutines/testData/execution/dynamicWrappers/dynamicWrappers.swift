import Main
import KotlinRuntime
import KotlinRuntimeSupport
import Testing
import Foundation

private func isDynamicWrapper(_ object: AnyObject) -> Bool {
    String(reflecting: type(of: object)).hasPrefix("KotlinDynamicWrappers.")
}

@Test
func suspendMemberWorksThroughABorrowedConformance() async throws {
    let greeter = makeAsyncGreeter()
    try #require(isDynamicWrapper(greeter as AnyObject))
    #expect(try await greeter.greet(name: "Swift") == "Hello, Swift")
    #expect(greeter is Service)
}

@Test
func classPositionCastsToTheAsyncInterface() async throws {
    let service = makeService()
    try #require(isDynamicWrapper(service))
    let greeter = try #require(service as? any AsyncGreeter)
    #expect(try await greeter.greet(name: "cast") == "Hello, cast")
    #expect(try await greetThroughKotlin(greeter: greeter, name: "Kotlin") == "Hello, Kotlin")
}

@Test
func hiddenFlowWithAnExportedSuperclassIterates() async throws {
    let flow = makeNumberFlow()
    try #require(isDynamicWrapper(flow.wrapped))
    #expect(flow.wrapped is Source)
    var values: [Int32] = []
    for try await value in flow.asAsyncSequence() {
        values.append(value)
    }
    #expect(values == [1, 2, 3])
}

// Without the `Self.__kotlinIsDynamicWrapper` clause, the abstract one trapped and the other ran `AsyncCallback`'s body.
@Test
func suspendingMembersReachTheHiddenOverrides() async throws {
    let callback = makeHiddenAsyncCallback()
    try #require(isDynamicWrapper(callback))
    #expect(try await callback.onEvent() == "hidden async event")
    #expect(try await callback.describe() == "HiddenAsyncCallback")
}

@Test
func classPositionCastsToTheFlowSupportProtocol() throws {
    let source = makeNumberSource()
    try #require(isDynamicWrapper(source))
    #expect(source is any KotlinFlow)
    #expect(!(source is any KotlinSharedFlow))
}

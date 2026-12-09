import Main
import Testing

@Test
func testThrowingFunction() throws {
    try #require(throws: Error.self) {
        try throwingFunctionThatThrows(value: "error")
    }
}

// KT-92014: overrides that omit `@Throws` inherit it from the overridden member.
func expectInheritedThrowsException(_ expectedMessage: String, _ body: () throws -> String) {
    do {
        _ = try body()
        Issue.record("expected InheritedThrowsException(\(expectedMessage))")
    } catch let error as InheritedThrowsException {
        #expect(error.message == expectedMessage)
    } catch {
        Issue.record("expected InheritedThrowsException, got \(type(of: error)): \(error)")
    }
}

@Test
func testOverrideWithoutThrowsIsExportedAsThrowing() throws {
    #expect(try OpenThrowsSubclass().foo(fail: false) == "open")
    #expect(try FinalThrowsSubclass().foo(fail: false) == "final")
    #expect(try GrandThrowsSubclass().foo(fail: false) == "grand")

    expectInheritedThrowsException("open") { try OpenThrowsSubclass().foo(fail: true) }
    expectInheritedThrowsException("final") { try FinalThrowsSubclass().foo(fail: true) }
    expectInheritedThrowsException("open") { try GrandThrowsSubclass().foo(fail: true) }
}

@Test
func testOverrideWithoutThrowsDispatchesThroughBase() throws {
    let values: [ThrowsBase] = [ThrowsBase(), OpenThrowsSubclass(), FinalThrowsSubclass(), GrandThrowsSubclass()]
    #expect(try values.map { try $0.foo(fail: false) } == ["base", "open", "final", "grand"])
    expectInheritedThrowsException("final") { try values[2].foo(fail: true) }
}

@Test
func testInterfaceImplementationWithoutThrowsIsExportedAsThrowing() throws {
    #expect(try ThrowsInterfaceImpl().bar(fail: false) == "impl")
    expectInheritedThrowsException("impl") { try ThrowsInterfaceImpl().bar(fail: true) }

    let existential: any ThrowsInterface = ThrowsInterfaceImpl()
    expectInheritedThrowsException("impl") { try existential.bar(fail: true) }
}

@Test
func testThrowingConstructor() throws {
    try #require(throws: Error.self) {
        try NonConstructible(value: "error")
    }
}

// KT-91847: the C bridge of a throwing `Nothing` function must not be `noreturn`, as it returns to report the exception.
@Test
func testThrowingNothingFunctionWithCustomException() throws {
    do {
        try throwingNothingCustom(value: "error")
    } catch {
        #expect(error is SampleException)
        #expect(String(describing: error).contains("custom – error"))
    }
}

@Test
func testThrowingNothingFunctionWithStdlibException() throws {
    do {
        try throwingNothingStdlib(value: "error")
    } catch {
        #expect(String(describing: error).contains("stdlib – error"))
    }
}

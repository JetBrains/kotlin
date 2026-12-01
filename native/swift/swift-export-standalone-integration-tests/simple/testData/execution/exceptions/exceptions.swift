import Main
import Testing

@Test
func testThrowingFunction() throws {
    try #require(throws: Error.self) {
        try throwingFunctionThatThrows(value: "error")
    }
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

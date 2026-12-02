import SuspendOperators
import Testing

@Test
func testSuspendSubscriptGetter() async throws {
    let a = SuspendGetter()

    #expect(try await a[1] == "item1")
}

@Test
func testSuspendSubscriptGetterWithSetterIsReadOnly() async throws {
    let a = SuspendGetterWithSetter()

    // The subscript has no setter, as Swift forbids one next to an async getter.
    a._set(index: 0, value: "zero")
    #expect(try await a[0] == "zero")
    await #expect(throws: Error.self) { try await a[1] }
}

@Test
func testSuspendArithmeticOperators() async throws {
    let one = SuspendArithmetic(value: 1), two = SuspendArithmetic(value: 2)

    #expect(try await (one + one).value == 2)
    #expect(try await one < two)
    #expect(try await !(one >= two))
}

@Test
func testSuspendInterfaceSubscriptGetter() async throws {
    // The class declares no `get` of its own, so the subscript of the protocol extension is used.
    #expect(try await SuspendDefaultIndexedImpl()[1] == "default1")
}

@Test
func testSuspendExistentialSubscriptGetter() async throws {
    let a: any SuspendDefaultIndexed = SuspendDefaultIndexedImpl()
    #expect(try await a[1] == "default1")
}

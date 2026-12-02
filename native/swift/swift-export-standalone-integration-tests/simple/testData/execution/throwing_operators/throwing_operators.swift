import ThrowingOperators
import Testing

@Test
func testThrowingSubscriptGetter() throws {
    let a = ThrowingGetter(size: 2)

    #expect(try a[1] == "item1")
    #expect(throws: Error.self) { try a[2] }
}

@Test
func testThrowingSubscriptGetterWithSetterIsReadOnly() throws {
    let a = ThrowingGetterWithSetter()

    // The subscript has no setter, as Swift forbids one next to a throwing getter.
    a._set(index: 0, value: "zero")
    #expect(try a[0] == "zero")
    #expect(throws: Error.self) { try a[1] }
}

@Test
func testThrowingSetterIsNotPartOfSubscript() throws {
    let a = ThrowingSetter()

    // The subscript has no setter, as Swift setters can not throw.
    try a._set(index: 0, value: "zero")
    #expect(a[0] == "zero")
    #expect(throws: Error.self) { try a._set(index: 1, value: "") }
    #expect(a[1] == "")
}

@Test
func testThrowingArithmeticOperators() throws {
    let one = ThrowingArithmetic(value: 1), max = ThrowingArithmetic(value: Int32.max), min = ThrowingArithmetic(value: Int32.min)

    #expect(try (one + one).value == 2)
    #expect(throws: Error.self) { try max + one }

    #expect(try (-one).value == -1)
    #expect(throws: Error.self) { try -min }
}

@Test
func testThrowingComparisonOperators() throws {
    let one = ThrowingArithmetic(value: 1), two = ThrowingArithmetic(value: 2), negative = ThrowingArithmetic(value: -1)

    #expect(try one < two)
    #expect(try one <= one)
    #expect(try !(one > two))
    #expect(try two >= one)
    #expect(throws: Error.self) { try one < negative }
}

@Test
func testThrowingInterfaceSubscriptGetter() throws {
    // The class declares no `get` of its own, so the subscript of the protocol extension is used.
    let a = ThrowingDefaultIndexedImpl()

    #expect(try a[1] == "default1")
    #expect(throws: Error.self) { try a[-1] }
    a._set(index: 0, value: "zero")
}

@Test
func testThrowingExistentialSubscriptGetter() throws {
    let a: any ThrowingDefaultIndexed = ThrowingDefaultIndexedImpl()

    #expect(try a[1] == "default1")
    #expect(throws: Error.self) { try a[-1] }
}

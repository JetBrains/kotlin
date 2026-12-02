import SubscriptOverrides
import Testing

@Test
func testInheritedSubscriptDispatchesToOverride() throws {
    #expect(Base()[1] == "base1")
    #expect(Derived()[1] == "derived1")
    #expect(GrandDerived()[1] == "grandDerived1")
    #expect((GrandDerived() as Base)[1] == "grandDerived1")
}

@Test
func testOverloadingSubscriptIsKept() throws {
    let a = Overloading()
    #expect(a[1] == "base1")
    #expect(a["key"] == "overloadingkey")
}

@Test
func testAbstractBaseSubscript() throws {
    #expect(AbstractImpl()[1] == "abstractImpl1")
}

@Test
func testInterfaceSubscripts() throws {
    #expect(IndexedImpl()[1] == "indexedImpl1")
    #expect(IndexedDerived()[1] == "indexedDerived1")
}

@Test
func testDerivedInterfaceSubscripts() throws {
    #expect(DerivedIndexedImpl()[1] == "derivedIndexedImpl1")

    let a = DerivedReadWriteIndexedImpl()
    #expect(a[1] == "derivedReadWriteIndexedImpl1")
    a[1] = "one"
    #expect(a.last == "one")
}

@Test
func testInterfaceDefaultSubscripts() throws {
    // These classes declare no `get` of their own, so the subscripts of the protocol extensions are used.
    #expect(DefaultIndexedImpl()[1] == "defaultIndexed1")
    #expect(DerivedDefaultIndexedImpl()[1] == "derivedDefaultIndexed1")
}

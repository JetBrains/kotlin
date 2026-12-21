import FunctionalType
import Testing
import ref_types
import optional_types
import primitive_types
import collection_types
import data
import receivers
import consume_consuming

@Test
func testCallingClosureSentToKotlin() throws {
    var i: Int = 0
    foo_consume_simple {
      i += 1
    }
    try #require(i == 0)
    call_consumed_simple_block()
    try #require(i == 1)
    call_consumed_simple_block()
    try #require(i == 2)
}

@Test
func testSimpleProduceBlock() throws {
    let block = foo_produce_simple()
    try #require(foo_produce_simple_counter == 0)
    block()
    try #require(foo_produce_simple_counter == 1)
    block()
    try #require(foo_produce_simple_counter == 2)
}

@Test
func testSimpleProduceBlockReturningInt() throws {
    let block = foo_produce_simple_int()
    try #require(block() == 1)
    try #require(block() == 2)
    try #require(block() == 3)
}

@Test
func testFunctionalTypeTypealias() throws {
    var i: Int = 0
    save_typealiased_callback {
      i += 2
    }
    try #require(i == 0)
    call_saved_callback()
    try #require(i == 2)
}

@Test
func testBlockWithRefType() throws {
    for _ in 0...1_000_000 {
        var lastB: Bar? = nil
        var receivedB: Bar? = nil
        saveRefBlock { b in
            lastB = b
            return Bar(i: b.i+1)
        }
        receivedB = callRefBlock(with: Bar(i: 0))
        try #require(receivedB!.i == 1)
        try #require(lastB!.i == 0)
    }
}

@Test
func testBlockWithOptRefType() throws {
    var lastB: Bar? = nil
    var receivedB: Bar? = nil
    saveOptRefBlock { b in
        lastB = b
        return b.flatMap { it in Bar(i: it.i+1) }
    }
    receivedB = callOptRefBlock(with: Bar(i: 0))
    try #require(receivedB!.i == 1)
    try #require(lastB!.i == 0)

    receivedB = callOptRefBlock(with: nil)
    try #require(receivedB == nil)
    try #require(lastB == nil)
}

@Test
func testProduceBlockWithOptRefType() throws {
    let block = produceOptionalId()
    var receivedB: Bar? = nil

    receivedB = block(Bar(i: 0))
    try #require(receivedB!.i == 1)
    try #require(last_seen_bar_by_produceOptionalId!.i == 0)

    receivedB = block(nil)
    try #require(receivedB == nil)
    try #require(last_seen_bar_by_produceOptionalId == nil)
}

@Test
func testBlockWithOptPrimType() throws {
    var last: Int32? = nil
    var received: Int32? = nil
    saveOptPrimBlock { i in
        last = i
        return i?.advanced(by: 1)
    }
    received = callOptPrimBlock(with: 0)
    try #require(received == 1)
    try #require(last == 0)

    received = callOptPrimBlock(with: nil)
    try #require(received == nil)
    try #require(last == nil)
}

@Test
func testBlockWithPrimType() throws {
    var last: Int8? = nil
    var received: Int8? = nil
    savePrimBlock { byte in
        last = byte
        return byte+1
    }

    received = callPrimBlock(with: 0)
    try #require(received == 1)
    try #require(last == 0)
}

@Test
func testBlockWithListType() throws {
    var last: [Int32] = []
    var received: [Int32] = []
    saveListBlock { it in
        last = it
        return it.reversed()
    }

    received = callListBlock(with: [1, 2, 3])
    try #require(received == [3, 2, 1])
    try #require(last == [1, 2, 3])
}

@Test
func testProduceBlockWithListType() throws {
    let block = produceListId()
    var received: [Int32] = []

    received = block([1, 2, 3])
    try #require(received == [3, 2, 1])
    try #require(last_seen_bar_by_produceListId == [1, 2, 3])
}

@Test
func testFunctionWithIntReceiver() throws {
    var received: Int32? = nil
    fooReceiverInt { it in
        received = it
    }
    try #require(received == 5)
}

@Test
func testFunctionWithStringReceiver() throws {
    var received: String? = nil
    fooReceiverString { it in
        received = it
    }
    try #require(received == "hello")
}

@Test
func testFunctionWithBarReceiver() throws {
    var received: Bar? = nil
    fooReceiverBar { it in
        received = it
    }
    try #require(received!.i == 5)
}

@Test
func testFunctionWithListReceiver() throws {
    var received: [Int32]? = nil
    fooReceiverList { it in
        received = it
    }
    try #require(received!.count == 3)
    try #require(received == [1, 2, 3])
}

@Test
func testProduceBlockWithStringReceiver() throws {
    let block = produceWithStringReceiver()
    var received: String = ""

    received = block("hello")
    try #require(received == "hellohello")
    try #require(last_seen_bar_by_produceWithStringReceiver == "hello")
}

@Test
func testConsumeConsuming() throws {
    var range: Swift.ClosedRange<Swift.Int32>? = nil
    foo_consume_consuming { block in
        range = block(1, 3)
    }
    #expect(range!.contains(2))
    #expect(!range!.contains(11))
}

@Test
func testListOfClosuresSentToKotlin() throws {
    saveBlockList(blocks: [{ 1 }, { 2 }, { 39 }])
    try #require(callSavedBlocks() == 42)
    // Still callable after the array that carried them is long gone.
    try #require(callSavedBlocks() == 42)
}

@Test
func testListOfClosuresProducedByKotlin() throws {
    let blocks = produceBlockList()
    try #require(blocks.count == 2)
    try #require(blocks[0]() == 1)
    try #require(blocks[1]() == 2)
}

// Closures whose parameters are generic classes, called by Kotlin with its own `Box<String>`.

@Test
func testClosureReceivesGenericClassFromKotlin() throws {
    #expect(produceBox { box in box.t as? String ?? "not a String" } == "plain")
}

@Test
func testReceiverClosureReceivesGenericClassFromKotlin() throws {
    #expect(produceExtBox { box in box.t as? String ?? "not a String" } == "receiver")
}

@Test
func testContextClosureReceivesGenericClassFromKotlin() throws {
    #expect(produceCtxBox { box in box.t as? String ?? "not a String" } == "context")
}

@Test
func testTypealiasedClosureReceivesListOfGenericClassesFromKotlin() throws {
    #expect(takeTakeListAliasOfBoxes { list in list.map { ($0 as? Box)?.t as? String ?? "?" }.joined(separator: ",") } == "a,b")
}

@Test
func testClosureReturnedByKotlinPassesGenericClassToSwiftClosure() throws {
    let produce = returnProduceBoxToCallback()
    #expect(produce { box in box.t as? String ?? "not a String" } == "nested")
}

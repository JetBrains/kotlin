import ContextClosures
import Testing

@Test
func swiftClosureWithTwoContextParameters() throws {
    let result = callContextBlockA { context, receiver, string in
        "context:" + context.0.name + context.1.name + String(receiver) + string
    }
    #expect(result == "context:ab1s")
}

@Test
func swiftClosureWithTheSameParameterTypes() throws {
    let result = callPlainBlockA { a, b, number, string in
        "plain:" + a.name + b.name + String(number) + string
    }
    #expect(result == "plain:ab1s")
}

@Test
func swiftClosureWithOneContextParameter() throws {
    #expect(callContextBlockC { context, string in "context:" + context.name + string } == "context:cs")
    #expect(callPlainBlockC { context, string in "plain:" + context.name + string } == "plain:cs")
}

@Test
func kotlinClosureWithTwoContextParameters() throws {
    let block = contextBlockB()
    #expect(block((ContextB(name: "b"), ContextA(name: "a")), "r", 2) == "context:bar2")
}

@Test
func kotlinClosureWithTheSameParameterTypes() throws {
    let block = plainBlockB()
    #expect(block(ContextB(name: "b"), ContextA(name: "a"), "r", 2) == "plain:bar2")
}

@Test
func kotlinClosureWithOneContextParameter() throws {
    #expect(contextBlockD()(Context(name: "c"), 3) == "context:c3")
    #expect(plainBlockD()(Context(name: "c"), 3) == "plain:c3")
}

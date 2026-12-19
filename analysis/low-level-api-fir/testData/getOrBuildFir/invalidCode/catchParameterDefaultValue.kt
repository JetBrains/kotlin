// LOOK_UP_FOR_ELEMENT_OF_TYPE: KtExpression

class TestException(val message: String = "") : Throwable()

fun exceptionFrom(block: () -> TestException): TestException = block()

fun test(text: String) {
    try { } catch (e: TestException = <expr>TestException()</expr>) { }
    try { } catch (e: TestException = TestException(<expr_1>text</expr_1>)) { }
    try { } catch (e: TestException = exceptionFrom {
        text.length
        <expr_2>TestException()</expr_2>
    }) { }
    try { } catch (e: TestException = <expr_3>unresolved()</expr_3>) { }
}

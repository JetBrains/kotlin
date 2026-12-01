// ISSUE: KT-92240
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92240

interface I

class C : I {
    fun I.foo() = "ret"
}

fun I.test() {
    // The compiler resolves `foo` with `this` smart cast to `C`
    (this as C).<expr>foo</expr>()
}

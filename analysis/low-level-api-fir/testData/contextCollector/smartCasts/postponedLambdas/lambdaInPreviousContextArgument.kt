// LANGUAGE: +ExplicitContextArguments
// ISSUE: KT-92470

context(callback: () -> Unit, value: Any)
fun consume() = Unit

fun test() {
    var a: Any?
    a = 42
    consume(callback = { a = null }, value = <expr>a</expr>)
}

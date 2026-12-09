// LANGUAGE: +ExplicitContextArguments
// ISSUE: KT-92470

class Ctx

context(ctx: Ctx)
fun consume(value: Int) = Unit

fun later(block: () -> Unit): Int = 0

fun test(flag: Boolean) {
    var a: Any? = ""
    consume(ctx = if (flag) { a = 1; Ctx() } else Ctx(), value = if (a is String) later { <expr>a</expr> } else 0)
}

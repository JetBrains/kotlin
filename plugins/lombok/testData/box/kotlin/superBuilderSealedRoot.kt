// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// A sealed class is abstract, so like an abstract one it gets only the abstract builder.
@SuperBuilder
sealed class Expr(val id: Int)

@SuperBuilder
class Num(id: Int, val value: Int) : Expr(id)

@SuperBuilder
class Sum(id: Int, val left: Expr, val right: Expr) : Expr(id)

fun eval(e: Expr): Int = when (e) {
    is Num -> e.value
    is Sum -> eval(e.left) + eval(e.right)
}

fun box(): String {
    val one = Num.builder().id(1).value(1).build()
    val two = Num.builder().value(2).id(2).build()
    val sum: Expr = Sum.builder().id(3).left(one).right(two).build()

    assertEquals(3, sum.id)
    assertEquals(3, eval(sum))

    return "OK"
}

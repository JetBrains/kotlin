// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// The default value of `b` refers to another parameter of the parent constructor.
@SuperBuilder
open class Parent(val a: Int, val b: Int = a + 1)

// `b` is declared before `a`, so `build()` resolves the value of `b` before that of `a`, which the inherited
// default refers to. The default can't be used then: an unset `b` gets the value of its builder field.
@SuperBuilder
class ReversedChild(b: Int, a: Int, val c: Int) : Parent(a, b)

// The parent parameter `a` receives an expression, not a parameter of the child constructor, so nothing in
// `build()` provides the value the inherited default refers to. The default can't be used either.
@SuperBuilder
class ExpressionChild(x: Int, b: Int, val c: Int) : Parent(x * 2, b)

fun box(): String {
    val reversed = ReversedChild.builder().a(10).c(3).build()
    assertEquals(10, reversed.a)
    assertEquals(0, reversed.b)
    assertEquals(3, reversed.c)
    assertEquals(5, ReversedChild.builder().a(10).b(5).c(3).build().b)

    val expression = ExpressionChild.builder().x(10).c(3).build()
    assertEquals(20, expression.a)
    assertEquals(0, expression.b)
    assertEquals(3, expression.c)
    assertEquals(5, ExpressionChild.builder().x(10).b(5).c(3).build().b)

    return "OK"
}

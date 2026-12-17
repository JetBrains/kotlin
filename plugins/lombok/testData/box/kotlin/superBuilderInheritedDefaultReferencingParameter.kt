// ISSUE: KT-86149
// IGNORE_BACKEND_K2: JVM
// Fails with an IR validation error: the default value copied from `Parent` refers to a parameter of its constructor.

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// The default value of `b` refers to another parameter of the parent constructor.
@SuperBuilder
open class Parent(val a: Int, val b: Int = a + 1)

@SuperBuilder
class Child(a: Int, b: Int, val c: Int) : Parent(a, b)

fun box(): String {
    val parent = Parent.builder().a(1).build()
    assertEquals(2, parent.b)

    val child = Child.builder().a(10).c(3).build()
    assertEquals(10, child.a)
    assertEquals(11, child.b)
    assertEquals(3, child.c)

    return "OK"
}

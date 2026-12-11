// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// A hand-written builder class of the right shape is completed by Lombok instead of being generated, and its
// helpers are inherited by the builders of the subclasses.
@SuperBuilder
open class Parent(val a: String) {
    abstract class ParentBuilder<C : Parent, B : ParentBuilder<C, B>> {
        fun twice(value: String): B = a(value + value)
    }
}

@SuperBuilder
class Child(a: String, val b: Int) : Parent(a)

fun box(): String {
    val parent = Parent.builder().twice("p").build()
    assertEquals("pp", parent.a)

    val child = Child.builder().b(1).twice("c").build()
    assertEquals("cc", child.a)
    assertEquals(1, child.b)

    val child2: Child = Child.builder().a("x").b(2).build()
    assertEquals("x", child2.a)
    assertEquals(2, child2.b)

    return "OK"
}

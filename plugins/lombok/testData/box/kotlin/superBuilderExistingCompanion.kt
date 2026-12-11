// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// `builder()` goes into an existing companion object, whatever its name.
@SuperBuilder
open class Parent(val a: String) {
    companion object {
        const val DEFAULT = "default"
        fun withDefault(): Parent = builder().a(DEFAULT).build()
    }
}

@SuperBuilder
class Child(a: String, val b: Int) : Parent(a) {
    companion object Factory {
        fun make(b: Int): Child = builder().a("made").b(b).build()
    }
}

// An empty companion.
@SuperBuilder
class EmptyCompanion(val x: Int) {
    companion object
}

// The companion object of the parent doesn't host the child's `builder()`.
@SuperBuilder
class ChildWithoutCompanion(a: String, val c: Long) : Parent(a)

fun box(): String {
    assertEquals("default", Parent.withDefault().a)

    val made = Child.make(5)
    assertEquals("made", made.a)
    assertEquals(5, made.b)

    assertEquals(1, Child.Factory.builder().a("x").b(1).build().b)
    assertEquals(2, EmptyCompanion.builder().x(2).build().x)
    assertEquals(3, EmptyCompanion.Companion.builder().x(3).build().x)

    val child = ChildWithoutCompanion.builder().a("y").c(4L).build()
    assertEquals("y", child.a)
    assertEquals(4L, child.c)

    return "OK"
}

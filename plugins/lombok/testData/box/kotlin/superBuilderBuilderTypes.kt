// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder
open class Parent(val a: String)

@SuperBuilder
open class Child(a: String, val b: Int) : Parent(a)

@SuperBuilder
class GrandChild(a: String, b: Int, val c: Long) : Child(a, b)

fun box(): String {
    // Every step keeps the most specific builder type.
    val b0: GrandChild.GrandChildBuilder<*, *> = GrandChild.builder()
    val b1: GrandChild.GrandChildBuilder<*, *> = b0.a("a")
    val b2: GrandChild.GrandChildBuilder<*, *> = b1.b(1)
    val b3: GrandChild.GrandChildBuilder<*, *> = b2.c(2L)
    val grandChild: GrandChild = b3.build()
    assertEquals("a", grandChild.a)
    assertEquals(1, grandChild.b)
    assertEquals(2L, grandChild.c)

    // The builder of a subclass is a subtype of the builder of its superclass.
    val asChildBuilder: Child.ChildBuilder<*, *> = GrandChild.builder()
    val asParentBuilder: Parent.ParentBuilder<*, *> = GrandChild.builder()
    val built: Parent = asParentBuilder.a("p").build()
    assertEquals("p", built.a)
    assertEquals<Class<*>>(GrandChild::class.java, built.javaClass)
    assertEquals<Class<*>>(GrandChild::class.java, asChildBuilder.a("c").b(0).build().javaClass)

    // The self type flows through a generic helper bounded by the parent builder.
    val viaHelper = withA(Child.builder(), "helper").b(3).build()
    assertEquals("helper", viaHelper.a)
    assertEquals(3, viaHelper.b)

    return "OK"
}

fun <C : Parent, B : Parent.ParentBuilder<C, B>> withA(builder: Parent.ParentBuilder<C, B>, a: String): B =
    builder.a(a)

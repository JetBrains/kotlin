// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

class Outer {
    @SuperBuilder
    open class NestedParent(val a: String)

    @SuperBuilder
    class NestedChild(a: String, val b: Int) : NestedParent(a)
}

object Holder {
    @SuperBuilder
    open class InObjectParent(val a: String)

    // A child in another container.
    @SuperBuilder
    class InObjectChild(a: String, val b: Int) : Outer.NestedParent(a)
}

@SuperBuilder
internal open class InternalParent(val a: String)

@SuperBuilder
internal class InternalChild(a: String, internal val b: Int) : InternalParent(a)

@SuperBuilder
private open class PrivateParent(val a: String)

@SuperBuilder
private class PrivateChild(a: String, val b: Int) : PrivateParent(a)

fun box(): String {
    val nested = Outer.NestedChild.builder().a("a").b(1).build()
    assertEquals("a", nested.a)
    assertEquals(1, nested.b)

    assertEquals("o", Holder.InObjectParent.builder().a("o").build().a)

    val crossContainer = Holder.InObjectChild.builder().b(2).a("c").build()
    assertEquals("c", crossContainer.a)
    assertEquals(2, crossContainer.b)

    val internal = InternalChild.builder().a("i").b(3).build()
    assertEquals("i", internal.a)
    assertEquals(3, internal.b)

    val privateChild = PrivateChild.builder().a("p").b(4).build()
    assertEquals("p", privateChild.a)
    assertEquals(4, privateChild.b)

    return "OK"
}

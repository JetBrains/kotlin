// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder
open class Root(val a: String)

@SuperBuilder
open class Middle(a: String, val b: Int) : Root(a)

@SuperBuilder
class Leaf(a: String, b: Int, val c: Boolean) : Middle(a, b)

fun box(): String {
    val leaf = Leaf.builder().c(true).a("a").b(2).build()
    assertEquals("a", leaf.a)
    assertEquals(2, leaf.b)
    assertEquals(true, leaf.c)

    val leaf2: Leaf = Leaf.builder().b(3).c(false).a("x").build()
    assertEquals("x", leaf2.a)
    assertEquals(3, leaf2.b)
    assertEquals(false, leaf2.c)

    val middle = Middle.builder().b(1).a("m").build()
    assertEquals("m", middle.a)
    assertEquals(1, middle.b)
    assertEquals<Class<*>>(Middle::class.java, middle.javaClass)

    val root = Root.builder().a("r").build()
    assertEquals("r", root.a)
    assertEquals<Class<*>>(Root::class.java, root.javaClass)

    return "OK"
}

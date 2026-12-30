// ISSUE: KT-86149
// DUMP_KT_IR

// MODULE: lib
// FILE: lib.kt

import lombok.Builder
import lombok.Singular
import lombok.experimental.SuperBuilder

// The parent's builder is read back from the binaries of another module, its `@Builder.Default` and `@Singular`
// fields included.
@SuperBuilder(toBuilder = true)
open class Parent(
    val a: String,
    val defaulted: Int = 42,
    @field:Singular("tag")
    val tags: List<String>,
)

@SuperBuilder(toBuilder = true)
abstract class AbstractParent(val x: Int)

// MODULE: main(lib)
// FILE: main.kt

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder(toBuilder = true)
class Child(a: String, defaulted: Int, tags: List<String>, val b: Int) : Parent(a, defaulted, tags)

@SuperBuilder(toBuilder = true)
class ConcreteChild(x: Int, val y: Int) : AbstractParent(x)

fun box(): String {
    val parent = Parent.builder().a("1").tag("t").build()
    assertEquals("1", parent.a)
    assertEquals(42, parent.defaulted)
    assertEquals(listOf("t"), parent.tags)

    val child = Child.builder().b(1).a("2").tag("x").tag("y").build()
    assertEquals("2", child.a)
    assertEquals(1, child.b)
    // TODO: decide something about default value stubs
    //assertEquals(42, child.defaulted)
    assertEquals(listOf("x", "y"), child.tags)

    val child2 = child.toBuilder().defaulted(0).build()
    assertEquals(0, child2.defaulted)
    assertEquals(1, child2.b)

    val concrete = ConcreteChild.builder().x(3).y(4).build()
    assertEquals(3, concrete.x)
    assertEquals(4, concrete.y)
    assertEquals(5, concrete.toBuilder().x(5).build().x)

    return "OK"
}

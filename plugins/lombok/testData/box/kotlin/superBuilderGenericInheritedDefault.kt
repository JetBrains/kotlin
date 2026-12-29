// ISSUE: KT-86149
// WITH_STDLIB

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// The default value of `values` mentions the type parameter `BT` of `Box`.
@SuperBuilder
open class Box<BT>(val value: BT, val values: List<BT> = listOf(value))

// `NamedBox` inherits the default of `values`, which has to be expressed with its own type parameter `NT`.
@SuperBuilder
open class NamedBox<NT>(value: NT, values: List<NT>, val name: String) : Box<NT>(value, values)

// The same two levels further down, with a fixed type argument in between.
@SuperBuilder
class IntBox(value: Int, values: List<Int>, name: String) : NamedBox<Int>(value, values, name)

fun box(): String {
    val named = NamedBox.builder<String>().value("v").name("n").build()
    assertEquals(listOf("v"), named.values)
    assertEquals(listOf("a", "b"), NamedBox.builder<String>().value("v").values(listOf("a", "b")).name("n").build().values)

    val intBox = IntBox.builder().value(1).name("n").build()
    assertEquals(listOf(1), intBox.values)

    return "OK"
}

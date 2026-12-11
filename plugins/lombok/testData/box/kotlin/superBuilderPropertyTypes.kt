// ISSUE: KT-86149
// WITH_STDLIB

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

enum class Color { RED, GREEN }

@SuperBuilder
open class Primitives(
    val b: Byte,
    val s: Short,
    val i: Int,
    val l: Long,
    val f: Float,
    val d: Double,
    val c: Char,
    val z: Boolean,
)

@SuperBuilder
class Everything(
    b: Byte,
    s: Short,
    i: Int,
    l: Long,
    f: Float,
    d: Double,
    c: Char,
    z: Boolean,
    val nullableString: String?,
    val nullableInt: Int?,
    val ints: IntArray,
    val strings: Array<String>,
    val list: List<String?>,
    val map: Map<String, List<Int>>,
    val function: (Int) -> String,
    val color: Color,
    val uint: UInt,
    var mutable: String,
) : Primitives(b, s, i, l, f, d, c, z)

fun box(): String {
    val e = Everything.builder()
        .b(1)
        .s(2)
        .i(3)
        .l(4L)
        .f(5.0f)
        .d(6.0)
        .c('7')
        .z(true)
        .nullableString(null)
        .nullableInt(8)
        .ints(intArrayOf(9))
        .strings(arrayOf("10"))
        .list(listOf("11", null))
        .map(mapOf("12" to listOf(12)))
        .function { "f$it" }
        .color(Color.GREEN)
        .uint(13u)
        .mutable("14")
        .build()

    assertEquals(1, e.b)
    assertEquals(2, e.s)
    assertEquals(3, e.i)
    assertEquals(4L, e.l)
    assertEquals(5.0f, e.f)
    assertEquals(6.0, e.d)
    assertEquals('7', e.c)
    assertEquals(true, e.z)
    assertEquals(null, e.nullableString)
    assertEquals(8, e.nullableInt)
    assertEquals(9, e.ints.single())
    assertEquals("10", e.strings.single())
    assertEquals(listOf("11", null), e.list)
    assertEquals(mapOf("12" to listOf(12)), e.map)
    assertEquals("f15", e.function(15))
    assertEquals(Color.GREEN, e.color)
    assertEquals(13u, e.uint)
    assertEquals("14", e.mutable)

    e.mutable = "changed"
    assertEquals("changed", e.mutable)

    return "OK"
}

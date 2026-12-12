// ISSUE: KT-86149
// FULL_JDK
// WITH_STDLIB

import lombok.Singular
import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder(setterPrefix = "set")
open class Y(
    val a: Int,
    @Singular val aStrings: Iterable<String>,
)

@SuperBuilder
open class X(
    a: Int,
    aStrings: Iterable<String>,
    val b: Int,
    @Singular("singleBList") val bList: List<Int>,
    @Singular val tags: Set<String>,
    @Singular val numbers: Map<String, Int>,
) : Y(a, aStrings)

interface I {
    val i: Int get() = 42
}

@SuperBuilder
class Z(
    a: Int,
    aStrings: Iterable<String>,
    b: Int,
    bList: List<Int>,
    tags: Set<String>,
    numbers: Map<String, Int>,
    val c: Int,
) : X(a, aStrings, b, bList, tags, numbers), I

fun box(): String {
    val z = Z.builder()
        .setA(1)
        .setAString("a")
        .clearAStrings()
        .setAString("a1")
        .setAStrings(listOf("a2", "a3"))
        .b(2)
        .singleBList(1)
        .bList(listOf(2, 3))
        .tag("t1")
        .tag("t1")
        .tags(setOf("t2"))
        .number("one", 1)
        .numbers(mapOf("two" to 2))
        .c(3)
        .build()

    assertEquals(1, z.a)
    assertEquals(listOf("a1", "a2", "a3"), z.aStrings.toList())
    assertEquals(2, z.b)
    assertEquals(listOf(1, 2, 3), z.bList)
    assertEquals(setOf("t1", "t2"), z.tags)
    assertEquals(mapOf("one" to 1, "two" to 2), z.numbers)
    assertEquals(3, z.c)
    assertEquals(42, z.i)

    // Nothing added: an empty collection, never null.
    val empty = X.builder().setA(0).b(0).build()
    assertEquals(emptyList(), empty.aStrings.toList())
    assertEquals(emptyList(), empty.bList)
    assertEquals(emptySet(), empty.tags)
    assertEquals(emptyMap(), empty.numbers)

    return "OK"
}

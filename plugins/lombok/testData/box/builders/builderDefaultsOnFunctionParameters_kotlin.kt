// ISSUE: KT-90154
import lombok.Builder
import kotlin.test.assertEquals

const val Y = 20
var counter = 0
fun next(): Int = ++counter

class Entity private constructor(val a: Int, val b: Int, val c: Int, val d: Int) {
    companion object {
        const val X = 10

        @Builder
        fun of(
            a: Int = 1,
            b: Int = a + 1,
            c: Int = next(),
            d: Int = X + Y,
        ): Entity = Entity(a, b, c, d)
    }
}

fun box(): String {
    val defaults = Entity.builder().build()
    assertEquals(1, defaults.a)
    assertEquals(2, defaults.b)
    assertEquals(1, defaults.c)
    assertEquals(30, defaults.d)
    assertEquals(1, counter)

    val custom = Entity.builder().a(5).build()
    assertEquals(5, custom.a)
    assertEquals(6, custom.b)
    assertEquals(2, custom.c)
    assertEquals(30, custom.d)
    assertEquals(2, counter)

    val explicit = Entity.builder().a(5).b(0).c(0).d(0).build()
    assertEquals(5, explicit.a)
    assertEquals(0, explicit.b)
    assertEquals(0, explicit.c)
    assertEquals(0, explicit.d)
    assertEquals(2, counter)

    return "OK"
}

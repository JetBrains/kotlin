// ISSUE: KT-90154
// WITH_STDLIB
import lombok.Builder
import kotlin.test.assertEquals

// The default arguments of a generic member `@Builder` function in a generic class use both the instance
// (and through it the class's type parameter) and the function's own type parameter.
class Holder<E>(val element: E) {
    @Builder
    fun <P> pair(first: E = element, second: List<P> = emptyList()): Pair<E, List<P>> = first to second
}

fun box(): String {
    val holder = Holder("e")
    assertEquals("e" to emptyList(), holder.builder<Int>().build())
    assertEquals("x" to listOf(1), holder.builder<Int>().first("x").second(listOf(1)).build())
    return "OK"
}

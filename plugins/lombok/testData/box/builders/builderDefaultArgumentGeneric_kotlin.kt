// ISSUE: KT-90154
// WITH_STDLIB
import lombok.Builder
import kotlin.test.assertEquals

// The default argument of a generic `@Builder` function refers to the function's own type parameter.
class Holder<T> private constructor(val items: List<T>) {
    companion object {
        @Builder
        fun <T> of(items: List<T> = emptyList()): Holder<T> = Holder(items)
    }
}

fun box(): String {
    assertEquals(emptyList(), Holder.builder<String>().build().items)
    assertEquals(listOf("OK"), Holder.builder<String>().items(listOf("OK")).build().items)
    return "OK"
}

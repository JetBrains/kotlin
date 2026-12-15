// ISSUE: KT-90154
// WITH_STDLIB
import lombok.Builder
import kotlin.test.assertEquals

// The default arguments of a secondary constructor `@Builder` in a generic class refer to the class's
// type parameter, to an earlier parameter, and to a non-constant member of the companion object.
class Box<T>(val items: List<T>, val label: String) {
    @Builder
    constructor(head: List<T> = emptyList(), tail: List<T> = head, label: String = DEFAULT_LABEL) : this(head + tail, label)

    companion object {
        val DEFAULT_LABEL = "default"
    }
}

fun box(): String {
    val defaults = Box.builder<String>().build()
    assertEquals(emptyList(), defaults.items)
    assertEquals("default", defaults.label)

    val custom = Box.builder<String>().head(listOf("a")).build()
    assertEquals(listOf("a", "a"), custom.items)
    return "OK"
}

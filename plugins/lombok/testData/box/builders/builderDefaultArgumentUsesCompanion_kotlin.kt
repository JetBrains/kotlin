// ISSUE: KT-90154
import lombok.Builder
import kotlin.test.assertEquals

// The default arguments of a companion `@Builder` function use non-constant members of the companion,
// so unlike a `const val` they are not folded and still read the companion instance.
class Entity private constructor(val name: String, val other: String) {
    companion object {
        val DEFAULT_NAME = "d"
        fun fallback() = "f"

        @Builder
        fun of(name: String = DEFAULT_NAME, other: String = fallback()): Entity = Entity(name, other)
    }
}

fun box(): String {
    val defaults = Entity.builder().build()
    assertEquals("d", defaults.name)
    assertEquals("f", defaults.other)
    return "OK"
}

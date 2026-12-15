// ISSUE: KT-90154
import lombok.Builder
import kotlin.test.assertEquals

// The default argument of a member `@Builder` function reads the instance the function is called on.
class Service(val base: Int) {
    @Builder
    fun make(x: Int = base + 1): Int = x
}

fun box(): String {
    assertEquals(42, Service(41).builder().build())
    assertEquals(7, Service(41).builder().x(7).build())
    return "OK"
}

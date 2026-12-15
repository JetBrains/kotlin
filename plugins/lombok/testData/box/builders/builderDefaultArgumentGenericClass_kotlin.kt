// ISSUE: KT-92742
// WITH_STDLIB
// IGNORE_BACKEND: JVM
import lombok.Builder
import kotlin.test.assertEquals

// The default argument of a primary constructor parameter refers to the class's type parameter.
@Builder
class Box<T>(@Builder.Default val items: List<T> = emptyList())

fun box(): String {
    assertEquals(emptyList(), Box.builder<String>().build().items)
    assertEquals(listOf("OK"), Box.builder<String>().items(listOf("OK")).build().items)
    return "OK"
}

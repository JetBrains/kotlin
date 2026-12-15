import kotlin.test.*

class Inheriting : Base()

class Overriding : Base() {
    internal override fun foo() = 10
}

fun main() {
    // The internal members of the friend `lib` are inherited as fake overrides.
    assertEquals(1, Inheriting().foo())
    assertEquals(2, Inheriting().bar)
    assertEquals(10, Overriding().callFoo())
    assertEquals(3, internalTopLevel())
}

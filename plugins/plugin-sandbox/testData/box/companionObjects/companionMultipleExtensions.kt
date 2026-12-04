// WITH_STDLIB

import kotlin.test.assertEquals
import org.jetbrains.kotlin.plugin.sandbox.WithCompanion
import org.jetbrains.kotlin.plugin.sandbox.CompanionWithFoo

interface Base {
    fun value(): String = "OK"
}

@WithCompanion(Base::class)
@CompanionWithFoo
class Implicit {
}

@WithCompanion(Base::class)
@CompanionWithFoo
class Explicit {
    companion object
}

@WithCompanion(Base::class)
@CompanionWithFoo
class Named {
    companion object Static
}

fun box(): String {
    assertEquals("OK", Implicit.value())
    assertEquals("OK", Implicit.Companion.value())
    assertEquals(10, Implicit.foo())
    assertEquals("OK", Explicit.value())
    assertEquals("OK", Explicit.Companion.value())
    // foo() not added to an explicit companion object.
    assertEquals("OK", Named.value())
    assertEquals("OK", Named.Static.value())
    // foo() not added to an explicit companion object.
    return "OK"
}

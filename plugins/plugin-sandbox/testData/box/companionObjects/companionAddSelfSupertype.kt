// WITH_STDLIB

import kotlin.test.assertEquals
import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion(Implicit::class)
interface Implicit {
    fun value(): String = "OK"
}

@WithCompanion(Explicit::class)
interface Explicit {
    fun value(): String = "OK"

    companion object
}

@WithCompanion(Implicit::class)
interface Named {
    fun value(): String = "OK"

    companion object Static
}

fun box(): String {
    assertEquals("OK", Implicit.value())
    assertEquals("OK", Implicit.Companion.value())
    assertEquals("OK", Explicit.value())
    assertEquals("OK", Explicit.Companion.value())
    assertEquals("OK", Named.value())
    assertEquals("OK", Named.Static.value())
    return "OK"
}

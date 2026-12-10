// WITH_STDLIB

import kotlin.test.assertEquals
import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion(Implicit::class)
interface Implicit {
    fun value(): String = "Implicit"
}

@WithCompanion(Explicit::class)
interface Explicit {
    fun value(): String = "Explicit"

    companion object
}

@WithCompanion(Named::class)
interface Named {
    fun value(): String = "Named"

    companion object Static
}

fun box(): String {
    assertEquals("Implicit", Implicit.value())
    assertEquals("Implicit", Implicit.Companion.value())
    assertEquals("Explicit", Explicit.value())
    assertEquals("Explicit", Explicit.Companion.value())
    assertEquals("Named", Named.value())
    assertEquals("Named", Named.Static.value())
    return "OK"
}

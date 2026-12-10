// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB

import kotlin.test.assertEquals
import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

open class Base {
    open fun value(): String = "OK"
}

@WithCompanion(Base::class)
class Implicit {
}

@WithCompanion(Base::class)
class Explicit {
    companion object
}

@WithCompanion(Base::class)
class Named {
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

// ISSUE: KT-89739
// WITH_STDLIB

import lombok.Builder
import kotlin.properties.Delegates
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Builder
class Mutable {
    var x: Int = 0
        get() = 2 * field
        set(arg) { field = 2 * arg }

    var w: Int = 0

    private var <!BUILDER_PROPERTY_NOT_INCLUDED!>y<!>: String by Delegates.observable("OK") { _, _, _ ->
        w++
    }

    private val <!BUILDER_PROPERTY_NOT_INCLUDED!>zz<!> = mutableListOf<Boolean>()

    var <!BUILDER_PROPERTY_NOT_INCLUDED!>z<!>: List<Boolean>
        get() = zz
        set(arg) {
            zz.addAll(arg)
            zz.add(true)
        }

    fun res() = y

    companion object {
        fun create(): Mutable {
            return builder()
                .x(1)
                .y("Fail: y")
                .z(listOf(false, true))
                .build()
        }
    }
}

fun box(): String {
    val m = Mutable.create()
    assertEquals(4, m.x, "Fail x: ${m.x}")
    assertEquals(0, m.w, "Fail x: ${m.w}")
    assertTrue(m.z.size == 0, "Fail z: ${m.z}")

    return m.res()
}

// FULL_JDK
// DUMP_KT_IR
// ISSUE: KT-91284

import kotlin.test.assertEquals
import lombok.AccessLevel
import lombok.NoArgsConstructor

@NoArgsConstructor(staticName = "of", force = true, access = AccessLevel.NONE)
class K(val x: Int)

fun box(): String {
    // NoArgs constructor shouldn't be generated (neither the static factory nor the private constructor behind it)
    val parameterCounts = K::class.java.declaredConstructors.map { it.parameterCount }.sorted()
    assertEquals(listOf(1), parameterCounts)
    return "OK"
}

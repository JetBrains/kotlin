// TARGET_BACKEND: NATIVE
// MODULE: cinterop
// FILE: cenumvalues.def
strictEnums = Unsigned Signed Wide Alias
---
enum Unsigned { U_A = 1, U_B = 2, U_MAX = 0xFFFFFFFFu };
enum Signed { S_NEG = -5, S_ZERO = 0, S_POS = 7 };
enum Wide { W_SMALL = 1, W_BIG = 0x100000000 };
enum Alias { ALIAS_A = 1, ALIAS_B = 1, ALIAS_C = 2 };

// MODULE: main(cinterop)
// FILE: main.kt

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import cenumvalues.*
import kotlin.test.*

// The order of the entries of a C enum is not the declaration order, thus the test does not depend on it.
fun box(): String {
    assertEquals(setOf(1L, 2L, 0xFFFFFFFFL), Unsigned.entries.map { it.value.toLong() }.toSet())
    assertEquals(setOf(-5L, 0L, 7L), Signed.entries.map { it.value.toLong() }.toSet())
    assertEquals(setOf(1L, 0x100000000L), Wide.entries.map { it.value.toLong() }.toSet())
    assertEquals(setOf("ALIAS_A", "ALIAS_C"), Alias.entries.map { it.name }.toSet())

    assertSame(Unsigned.U_MAX, Unsigned.byValue(Unsigned.U_MAX.value))
    assertSame(Signed.S_NEG, Signed.byValue(Signed.S_NEG.value))
    assertSame(Wide.W_BIG, Wide.byValue(Wide.W_BIG.value))
    assertSame(Alias.ALIAS_A, Alias.ALIAS_B)
    assertSame(Alias.ALIAS_A, Alias.byValue(Alias.ALIAS_B.value))

    assertSame(Signed.S_ZERO, Signed.valueOf("S_ZERO"))
    for (entry in Signed.entries) {
        assertSame(entry, Signed.values()[entry.ordinal])
        assertSame(entry, Signed.entries[entry.ordinal])
    }
    return "OK"
}

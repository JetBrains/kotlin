// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs

// Entries whose constructor only stores constant arguments into final fields are constant objects.
// Access to them must not check the initialization state of the enum class.
// CHECK-NOT: @CallInitGlobalPossiblyLock({{.*}}@"state_global$WithFields"

enum class WithFields(
        val i: Int,
        val l: Long,
        val c: Char,
        val b: Boolean,
        val d: Double,
        val s: String,
        val u: UInt,
        val ul: ULong,
        val ub: UByte,
) {
    A(1, 2L, 'a', true, 1.5, "a", 1u, 2uL, 3u),
    B(-1, Long.MAX_VALUE, 'b', false, -0.0, "", UInt.MAX_VALUE, ULong.MAX_VALUE, 255u);

    val derived: String get() = "$s$i"
}

// CHECK-LABEL: define ptr @"kfun:#box(){}kotlin.String"
fun box(): String {
    val a = WithFields.A
    val b = WithFields.B
    if (a.i != 1 || a.l != 2L || a.c != 'a' || !a.b || a.d != 1.5 || a.s != "a") return "FAIL A: $a"
    if (a.u != 1u || a.ul != 2uL || a.ub != 3.toUByte()) return "FAIL A unsigned: ${a.u} ${a.ul} ${a.ub}"
    if (b.i != -1 || b.l != Long.MAX_VALUE || b.c != 'b' || b.b || b.d != -0.0 || b.s != "") return "FAIL B: $b"
    if (b.u != UInt.MAX_VALUE || b.ul != ULong.MAX_VALUE || b.ub != 255.toUByte()) return "FAIL B unsigned: ${b.u} ${b.ul} ${b.ub}"
    if (a.name != "A" || b.ordinal != 1) return "FAIL name/ordinal"
    if (a.derived != "a1") return "FAIL derived: ${a.derived}"
    if (WithFields.valueOf("B") !== b || WithFields.entries[0] !== a) return "FAIL identity"
    return "OK"
}

// FILE: ic.kt
@JvmInline
value class IC(val x: Int)

var x: IC? = IC(0)

fun takeNullable(ic: IC?) {}

fun returnElvis(): IC? = x ?: IC(1)

fun assignElvis() {
    x = x ?: IC(2)
}

fun localElvis(): Any? {
    val local: IC? = x ?: IC(3)
    return local
}

fun argumentElvis() {
    takeNullable(x ?: IC(4))
}

fun smartCast(y: IC?, c: Boolean): IC? = if (y != null && c) y else IC(5)

fun noBoxedBranch(c: Boolean): IC? = if (c) IC(6) else IC(7)

// FILE: int.kt
var y: Int? = 0

fun takeNullable(i: Int?) {}

fun returnElvisInt(): Int? = y ?: 1

fun assignElvisInt() {
    y = y ?: 2
}

fun localElvisInt(): Any? {
    val local: Int? = y ?: 3
    return local
}

fun argumentElvisInt() {
    takeNullable(y ?: 4)
}

fun smartCastInt(z: Int?, c: Boolean): Int? = if (z != null && c) z else 5

fun noBoxedBranchInt(c: Boolean): Int? = if (c) 6 else 7

// FILE: string.kt
@JvmInline
value class S(val s: String)

var z: S? = S("0")

fun takeNullable(s: S?) {}

fun returnElvisS(): S? = z ?: S("1")

fun localElvisS(): Any? {
    val local: S? = z ?: S("2")
    return local
}

fun argumentElvisS() {
    takeNullable(z ?: S("3"))
}

// @IcKt.class:
// 3 INVOKEVIRTUAL IC.unbox-impl
// 8 INVOKESTATIC IC.box-impl

// @IntKt.class:
// 3 intValue
// 8 valueOf

// @StringKt.class:
// 0 INVOKEVIRTUAL S.unbox-impl
// 1 INVOKESTATIC S.box-impl

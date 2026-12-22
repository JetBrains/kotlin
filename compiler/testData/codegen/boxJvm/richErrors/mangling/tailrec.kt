// LANGUAGE: +RichErrors
// WITH_STDLIB

// The tailrec function references a union type, so it is split into a hidden wrapper and a private `-impl` function.
// The recursive call in the moved body must still be turned into a loop.

error class Err

tailrec fun count(xs: List<Int | Err>, n: Int, acc: Int): Int =
    if (n == 0) acc else count(xs, n - 1, acc + xs.size)

class C {
    tailrec fun count(xs: List<Int | Err>, n: Int, acc: Int): Int =
        if (n == 0) acc else count(xs, n - 1, acc + xs.size)
}

fun box(): String {
    val xs = listOf<Int | Err>(1)
    val top = count(xs, 1_000_000, 0)
    if (top != 1_000_000) return "Fail top-level: $top"
    val member = C().count(xs, 1_000_000, 0)
    if (member != 1_000_000) return "Fail member: $member"
    return "OK"
}

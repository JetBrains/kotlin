// LANGUAGE: +RichErrors

import kotlin.test.assertEquals

error class E

tailrec fun sum(xs: List<Int | RichError>, acc: Int = 0, error: Boolean = false): Int = when {
    error -> 42
    xs.isEmpty() -> acc
    xs.first() is RichError -> sum(xs, acc, true)
    else -> sum(xs.drop(1), acc + (xs.first() as? Int ?: 0))
}

fun box(): String {
    assertEquals(6, sum(listOf<Int | RichError>(1, 2, 3)))
    assertEquals(42, sum(listOf<Int | RichError>(1, 2, E(), 3)))
    return "OK"
}

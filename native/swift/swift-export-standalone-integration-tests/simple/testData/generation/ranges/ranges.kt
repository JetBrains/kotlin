// KIND: STANDALONE
// MODULE: simple
// FILE: simple.kt

fun foo(): IntRange = 2 ..< 6

fun foo_opt(): IntRange? = 2 ..< 6

fun bar(): ClosedRange<Int> {
    return 2 .. 3
}

fun baz(): OpenEndRange<Long> {
    return 5L ..< 10L
}

fun accept(range: IntRange): LongRange = range.start.toLong() .. range.endInclusive.toLong()

fun acceptClosed(range: ClosedRange<Int>): OpenEndRange<Int> = range.start ..< range.endInclusive

fun unsupported(): ClosedRange<String> = "alpha" .. "omega"

fun acceptUnsupported(range: ClosedRange<String>): Unit = TODO() // unsupported input generic: exported as an erased protocol

fun acceptStarProjected(range: ClosedRange<*>): Unit = TODO() // exported as an erased protocol

fun returnStarProjected(): OpenEndRange<*> = TODO() // exported as an erased protocol

// MODULE: another
// FILE: another.kt

package some

fun foo(): IntRange = 2 ..< 6

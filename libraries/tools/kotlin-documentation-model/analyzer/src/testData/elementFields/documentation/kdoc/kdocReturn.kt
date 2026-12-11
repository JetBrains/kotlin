// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A function returning a documented value.
 *
 * @return half of the input
 */
fun half(value: Int): Int = value / 2

/**
 * A function whose return documentation contains a link.
 *
 * @return the rounded [Int]
 */
fun rounded(value: Double): Int = value.toInt()

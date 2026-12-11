// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * Data class with generated members.
 *
 * @property x the x coordinate
 */
data class Point(val x: Int)

/** Value class with generated members. */
@JvmInline
value class Wrapper(val value: Int)

// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A type used as a `@see` target.
 */
class Target

/**
 * A function with see-also links.
 *
 * @see Target
 * @see seeAlso
 */
fun seeAlso() {}

/**
 * A property with a see-also link.
 *
 * @see Target
 */
val target: Target get() = Target()

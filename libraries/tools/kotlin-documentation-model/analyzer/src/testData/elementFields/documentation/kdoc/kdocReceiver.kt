// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * An extension function with receiver documentation.
 *
 * @receiver the string to repeat
 */
fun String.repeated(times: Int): String = repeat(times)

/**
 * An extension property with receiver documentation.
 *
 * @receiver the string whose first character is returned
 */
val String.initial: Char get() = first()

/**
 * A context function with context-parameter documentation.
 *
 * @param value the value used as context
 */
context(value: Int)
fun contextValue(): Int = value

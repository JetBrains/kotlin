// MODULE: main
// FILE: sample/Test.kt
package sample


/**
 * A function with parameter documentation.
 *
 * @param value the value to print
 *   with a second line
 * @param label an optional label
 */
fun printValue(value: Int, label: String? = null) {}

/**
 * An extension with both receiver and value parameters.
 *
 * @param radix the radix used for conversion
 * @receiver the number to convert
 */
fun Int.toRadixString(radix: Int): String = toString(radix)

// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A function with exception documentation.
 *
 * @throws IllegalArgumentException when value is negative
 * @exception IllegalStateException when the operation is no longer valid
 */
fun checked(value: Int) {
    require(value >= 0)
}

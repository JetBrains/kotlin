// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A class with type-parameter documentation.
 *
 * @param T the element type
 * @see Parametrized
 * @property size the number of elements
 * @see Int
 */
class Parametrized<T>(val size: Int)


/**
 * A class with type-parameter documentation.
 *
 * @property size the number of elements
 * @see Int
 * @param T the element type
 * @see Parametrized
 *
 */
class Parametrized2<T>(val size: Int)

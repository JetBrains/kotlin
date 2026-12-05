// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * Links to a whole element and to all parameter-like parts of the documented
 * declaration: [Test], [p], [context], [T], and [this].
 */
context(context: Int)
fun <T> String.withAllParameterKinds(p: T): T = p

class Test
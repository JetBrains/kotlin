// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * refs to the overload [f] and [f2]
 */
val x = 0

fun f(i: Int) {}
fun f(s: String) {}

fun f2(i: String) {}
fun f2(s: Int) {}

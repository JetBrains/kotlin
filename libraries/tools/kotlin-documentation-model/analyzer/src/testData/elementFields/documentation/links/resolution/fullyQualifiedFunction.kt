// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * refs to the function [sample.fn] and the property [sample.x]
 */
val x = 0

/**
 * refs to the function [sample.fn] and the property [sample.x]
 */
fun fn(p: Int) {}

// FILE: sample/fn/Test2.kt
package sample.fn

fun fn(p: Int) {}

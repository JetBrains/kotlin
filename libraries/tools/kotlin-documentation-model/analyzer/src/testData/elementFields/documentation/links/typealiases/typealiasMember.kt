// MODULE: main
// FILE: sample/Test.kt
package sample

typealias F = String

/**
 * [sample.F.length] is unresolved, see #3521
 * [String.length] is resolved
 */
val usage = 0

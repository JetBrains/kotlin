// MODULE: main
// FILE: sample/Test.kt
package sample

class C
fun C.ensureActive() {}

/**
 * [C.ensureActive]
 */
class B

/**
 * [C.ensureActive]
 */
fun B.ensureActive() {}

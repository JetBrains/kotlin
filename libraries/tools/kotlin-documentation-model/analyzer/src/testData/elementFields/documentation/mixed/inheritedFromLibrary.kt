// MODULE: main
// FILE: sample/Test.kt
package sample

/** Kotlin class overriding library members without own docs. */
class Test : Runnable, Comparable<Test> {
    override fun run() {}

    override fun compareTo(other: Test): Int = 0

    override fun toString(): String = ""
}

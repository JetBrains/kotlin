// TARGET_BACKEND: JVM
// ISSUE: KT-92657

// FILE: lib.kt
package lib

private inline fun helper(): String {
    val f: (String) -> String = { it + "K" }
    return f("O")
}

internal inline fun outer(crossinline suffix: () -> String): String =
    object {
        fun run(): String = helper() + suffix()
    }.run()

// FILE: box.kt
package app

import lib.outer

fun box(): String = outer { "" }

// TARGET_BACKEND: JVM
// ISSUE: KT-92657

// FILE: lib.kt
package lib

private inline fun requestWithQuery(): String {
    val headerProvider: (String) -> String = { it + "K" }
    return headerProvider("O")
}

internal inline fun submitQuery(): String = requestWithQuery()

// FILE: box.kt
package app

import lib.submitQuery

fun box(): String = submitQuery()

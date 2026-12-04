// LANGUAGE: +LateinitVals
// WITH_STDLIB
// DISABLE_IR_VISIBILITY_CHECKS: ANY
// ^ InitializedPropertyAssignmentException is internal

// MODULE: lib
// FILE: lib.kt

class Holder {
    lateinit val value: String
}

lateinit val topLevel: String

// MODULE: main(lib)
// FILE: main.kt

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

fun secondAssignmentFailure(description: String, assign: () -> Unit): String? {
    try {
        assign()
    } catch (e: InitializedPropertyAssignmentException) {
        return null
    }
    return "FAIL: second assignment of $description did not throw"
}

fun box(): String {
    val holder = Holder()
    holder.value = "first"
    secondAssignmentFailure("value") { holder.value = "second" }?.let { return it }
    if (holder.value != "first") return "FAIL value: ${holder.value}"

    topLevel = "first"
    secondAssignmentFailure("topLevel") { topLevel = "second" }?.let { return it }
    if (topLevel != "first") return "FAIL topLevel: $topLevel"

    return "OK"
}

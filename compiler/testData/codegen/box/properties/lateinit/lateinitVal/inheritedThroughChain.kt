// LANGUAGE: +LateinitVals
// WITH_STDLIB
// DISABLE_IR_VISIBILITY_CHECKS: ANY
// ^ InitializedPropertyAssignmentException is internal

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

open class Top {
    lateinit val value: String

    fun read(): String = value
}

open class Middle : Top()

class Bottom : Middle()

fun box(): String {
    val bottom = Bottom()
    bottom.value = "OK"
    val middle: Middle = bottom
    try {
        middle.value = "second"
        return "FAIL: second assignment through Middle did not throw"
    } catch (e: InitializedPropertyAssignmentException) {
    }
    val top: Top = bottom
    return top.read()
}

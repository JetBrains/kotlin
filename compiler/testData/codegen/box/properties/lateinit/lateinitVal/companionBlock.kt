// LANGUAGE: +LateinitVals, +CompanionBlocks
// WITH_STDLIB
// DISABLE_IR_VISIBILITY_CHECKS: ANY
// ^ InitializedPropertyAssignmentException is internal

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

class Holder {
    companion {
        lateinit val value: String

        lateinit val restricted: String
            private set

        fun initialize() {
            restricted = "K"
        }
    }
}

fun box(): String {
    Holder.value = "O"
    try {
        Holder.value = "second"
        return "FAIL: second assignment did not throw"
    } catch (e: InitializedPropertyAssignmentException) {
    }
    Holder.initialize()
    return Holder.value + Holder.restricted
}

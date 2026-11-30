// LANGUAGE: +LateinitVals
// WITH_STDLIB
// DISABLE_IR_VISIBILITY_CHECKS: ANY
// ^ InitializedPropertyAssignmentException is internal

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

class Holder {
    lateinit val text: String
    lateinit val nullable: String?
    lateinit val number: Int
}

lateinit val topLevel: String

object Registry {
    lateinit val value: String
}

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

    holder.text = "first"
    secondAssignmentFailure("text") { holder.text = "second" }?.let { return it }
    if (holder.text != "first") return "FAIL text: ${holder.text}"

    holder.nullable = null
    secondAssignmentFailure("nullable") { holder.nullable = "second" }?.let { return it }
    if (holder.nullable != null) return "FAIL nullable: ${holder.nullable}"

    holder.number = 1
    secondAssignmentFailure("number") { holder.number = 2 }?.let { return it }
    if (holder.number != 1) return "FAIL number: ${holder.number}"

    topLevel = "first"
    secondAssignmentFailure("topLevel") { topLevel = "second" }?.let { return it }
    if (topLevel != "first") return "FAIL topLevel: $topLevel"

    Registry.value = "first"
    secondAssignmentFailure("Registry.value") { Registry.value = "second" }?.let { return it }
    if (Registry.value != "first") return "FAIL Registry.value: ${Registry.value}"

    return "OK"
}

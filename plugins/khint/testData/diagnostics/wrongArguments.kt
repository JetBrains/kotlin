// RUN_PIPELINE_TILL: FRONTEND

class Berth {
    fun assign(ship: String, hours: Int = 1) {}
}

fun measure(length: Int): Int = length
fun measure(length: Double): Double = length

fun test(berth: Berth) {
    berth.<!WHAT_TO_DO!>assign<!>(<!ARGUMENT_TYPE_MISMATCH!>7<!>)
    <!NONE_APPLICABLE!>measure<!>("long")
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, stringLiteral */

// RUN_PIPELINE_TILL: FRONTEND
// FILE: harbor/tools/Tide.kt
package harbor.tools

fun highTide(): Int = 4

// FILE: main.kt
fun test() {
    <!UNRESOLVED_REFERENCE, WHAT_TO_DO!>highTide<!>()
}

/* GENERATED_FIR_TAGS: functionDeclaration, integerLiteral */

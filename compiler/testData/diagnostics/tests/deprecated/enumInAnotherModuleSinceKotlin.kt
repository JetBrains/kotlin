// RUN_PIPELINE_TILL: FRONTEND
// API_VERSION: 2.3
// LANGUAGE: +ReportDeprecationsOnDeserializedEnumEntries

// MODULE: m1
// FILE: f1.kt
package p1

enum class E {
    @SinceKotlin("2.4")
    Future,
    Current
}

// MODULE: m2(m1)
// FILE: f2.kt
package p2

import p1.*

fun useSites() {
    val _ = E.<!UNRESOLVED_REFERENCE!>Future<!>
    val _ = E.Current
}

/* GENERATED_FIR_TAGS: enumDeclaration, enumEntry, functionDeclaration, localProperty, stringLiteral, unnamedLocalVariable */

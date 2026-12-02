// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ReportDeprecationsOnDeserializedEnumEntries

// MODULE: m1
// FILE: f1.kt
package p1

enum class SimpleE {
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    Hidden,
    @Deprecated("", level = DeprecationLevel.ERROR)
    Error,
    @Deprecated("", level = DeprecationLevel.WARNING)
    Warning,
    Simple
}

// MODULE: m2(m1)
// FILE: f2.kt
package p2

import p1.*

fun whenUse(e: SimpleE) {
    <!NO_ELSE_IN_WHEN!>when<!> (e) {
        SimpleE.<!UNRESOLVED_REFERENCE!>Hidden<!> -> Unit
        SimpleE.<!DEPRECATION_ERROR!>Error<!> -> Unit
        SimpleE.<!DEPRECATION!>Warning<!> -> Unit
        SimpleE.Simple -> Unit
    }
}

/* GENERATED_FIR_TAGS: enumDeclaration, enumEntry, functionDeclaration, whenExpression, whenWithSubject */

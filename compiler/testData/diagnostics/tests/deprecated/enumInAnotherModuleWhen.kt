// RUN_PIPELINE_TILL: CODEGEN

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
    when (e) {
        SimpleE.Hidden -> Unit
        SimpleE.Error -> Unit
        SimpleE.Warning -> Unit
        SimpleE.Simple -> Unit
    }
}

/* GENERATED_FIR_TAGS: enumDeclaration, enumEntry, functionDeclaration, whenExpression, whenWithSubject */

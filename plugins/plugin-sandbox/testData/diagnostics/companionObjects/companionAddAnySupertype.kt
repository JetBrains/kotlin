// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion(Any::class)
class <!CONFLICTING_INHERITED_JVM_DECLARATIONS!>Implicit<!> {
}

@WithCompanion(Any::class)
class Explicit {
    companion <!CONFLICTING_INHERITED_JVM_DECLARATIONS!>object<!>
}

@WithCompanion(Any::class)
class Named {
    companion <!CONFLICTING_INHERITED_JVM_DECLARATIONS!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */

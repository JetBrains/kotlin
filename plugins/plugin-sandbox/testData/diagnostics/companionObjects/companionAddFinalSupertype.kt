// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

class Base {
}

@WithCompanion(Base::class)
class Implicit {
    companion <!FINAL_SUPERTYPE!>object<!>
}

@WithCompanion(Base::class)
class Explicit {
    companion <!FINAL_SUPERTYPE!>object<!>
}

@WithCompanion(Base::class)
class Named {
    companion <!FINAL_SUPERTYPE!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */

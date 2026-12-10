// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Base

@WithCompanion(Base::class)
class <!COMPILER_PLUGIN_REDECLARATION!>Implicit<!> {
    interface <!REDECLARATION!>Companion<!>
}

@WithCompanion(Base::class)
class Explicit {
    interface <!REDECLARATION!>Companion<!>

    companion <!REDECLARATION!>object<!>
}

@WithCompanion(Base::class)
class Named {
    interface Companion

    companion object Static
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, interfaceDeclaration, nestedClass */

// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Base

@WithCompanion(Base::class)
class <!COMPILER_PLUGIN_REDECLARATION!>Implicit<!> {
    object <!REDECLARATION!>Companion<!>
}

@WithCompanion(Base::class)
class Explicit {
    object <!REDECLARATION!>Companion<!>

    companion <!REDECLARATION!>object<!>
}

@WithCompanion(Base::class)
class Named {
    object Companion

    companion object Static
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, interfaceDeclaration, nestedClass, objectDeclaration */

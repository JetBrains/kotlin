// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Base

@WithCompanion(Base::class)
class <!COMPILER_PLUGIN_REDECLARATION!>Implicit<!> {
    enum class <!REDECLARATION!>Companion<!>
}

@WithCompanion(Base::class)
class Explicit {
    enum class <!REDECLARATION!>Companion<!>

    companion <!REDECLARATION!>object<!>
}

@WithCompanion(Base::class)
class Named {
    enum class Companion

    companion object Static
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, enumDeclaration, interfaceDeclaration, nestedClass */

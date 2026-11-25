// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Base {
    fun value(): String = "OK"
}

<!SUPERTYPE_APPEARS_TWICE!>@WithCompanion(Base::class, Base::class)
class Implicit {
}<!>

@WithCompanion(Base::class, Base::class)
class Explicit {
    companion <!SUPERTYPE_APPEARS_TWICE!>object<!>
}

@WithCompanion(Base::class, Base::class)
class Named {
    companion <!SUPERTYPE_APPEARS_TWICE!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, functionDeclaration, interfaceDeclaration,
objectDeclaration, stringLiteral */

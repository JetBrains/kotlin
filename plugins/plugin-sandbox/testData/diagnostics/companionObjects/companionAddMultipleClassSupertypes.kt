// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

open class Base {
    fun value(): String = "OK"
}

<!MANY_CLASSES_IN_SUPERTYPE_LIST, SUPERTYPE_APPEARS_TWICE!>@WithCompanion(Base::class, Base::class)
class Implicit {
}<!>

@WithCompanion(Base::class, Base::class)
class Explicit {
    companion <!MANY_CLASSES_IN_SUPERTYPE_LIST, SUPERTYPE_APPEARS_TWICE!>object<!>
}

@WithCompanion(Base::class, Base::class)
class Named {
    companion <!MANY_CLASSES_IN_SUPERTYPE_LIST, SUPERTYPE_APPEARS_TWICE!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, functionDeclaration, objectDeclaration,
stringLiteral */

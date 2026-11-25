// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

enum class Base {
    Known
}

<!FINAL_SUPERTYPE!>@WithCompanion(Base::class)
class Implicit {
}<!>

@WithCompanion(Base::class)
class Explicit {
    companion <!FINAL_SUPERTYPE!>object<!>
}

@WithCompanion(Base::class)
class Named {
    companion <!FINAL_SUPERTYPE!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, equalityExpression, functionDeclaration,
interfaceDeclaration, nestedClass, objectDeclaration, sealed, stringLiteral, whenExpression, whenWithSubject */

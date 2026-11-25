// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

object Base {
}

<!SINGLETON_IN_SUPERTYPE!>@WithCompanion(Base::class)
class Implicit {
}<!>

@WithCompanion(Base::class)
class Explicit {
    companion <!SINGLETON_IN_SUPERTYPE!>object<!>
}

@WithCompanion(Base::class)
class Named {
    companion <!SINGLETON_IN_SUPERTYPE!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */

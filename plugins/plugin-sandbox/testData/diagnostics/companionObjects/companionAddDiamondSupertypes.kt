// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Left {
    fun value(): String = "Left"
}

interface Right {
    fun value(): String = "Right"
}

@WithCompanion(Left::class, Right::class)
<!MANY_INTERFACES_MEMBER_NOT_IMPLEMENTED!>class Implicit<!> {
}

@WithCompanion(Left::class, Right::class)
class Explicit {
    companion <!MANY_INTERFACES_MEMBER_NOT_IMPLEMENTED!>object<!>
}

@WithCompanion(Left::class, Right::class)
class Named {
    companion <!MANY_INTERFACES_MEMBER_NOT_IMPLEMENTED!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, functionDeclaration, interfaceDeclaration,
objectDeclaration, stringLiteral */

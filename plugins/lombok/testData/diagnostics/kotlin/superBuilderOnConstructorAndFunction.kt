// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

// Unlike `@Builder`, `@SuperBuilder` is `@Target(TYPE)`: it can't be put on a constructor or a function,
// which Kotlin's own annotation-target checker reports before Lombok sees anything.
class OnConstructors <!WRONG_ANNOTATION_TARGET!>@SuperBuilder<!> constructor(val id: Int) {
    <!WRONG_ANNOTATION_TARGET!>@SuperBuilder<!>
    constructor() : this(0)
}

class OnMembers {
    <!WRONG_ANNOTATION_TARGET!>@SuperBuilder<!>
    fun make(id: Int): OnConstructors = OnConstructors(id)

    <!WRONG_ANNOTATION_TARGET!>@SuperBuilder<!>
    val property: Int = 0
}

object OnObjectMembers {
    <!WRONG_ANNOTATION_TARGET!>@SuperBuilder<!>
    fun create(name: String): String = name
}

<!WRONG_ANNOTATION_TARGET!>@SuperBuilder<!>
fun topLevel(id: Int): Int = id

fun test() {
    OnConstructors.<!UNRESOLVED_REFERENCE!>builder<!>()
    OnMembers().<!UNRESOLVED_REFERENCE!>builder<!>()
    OnObjectMembers.<!UNRESOLVED_REFERENCE!>builder<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, objectDeclaration, primaryConstructor,
propertyDeclaration, secondaryConstructor */

// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92766
// WITH_STDLIB

import lombok.NoArgsConstructor

class Outer {
    @NoArgsConstructor
    class <!CONFLICTING_OVERLOADS!>Nested(var x: Int)<!>

    <!CONFLICTING_OVERLOADS!>fun Nested()<!> {}
}

@NoArgsConstructor
class <!CONFLICTING_OVERLOADS!>TopLevel(var x: Int)<!>

<!CONFLICTING_OVERLOADS!>fun TopLevel()<!> {}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, nestedClass, primaryConstructor, propertyDeclaration */

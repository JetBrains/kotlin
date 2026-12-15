// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92766
// WITH_STDLIB

import lombok.NoArgsConstructor

class <!CONFLICTING_OVERLOADS!>Outer<!> {
    @NoArgsConstructor
    class Nested(var x: Int)

    <!CONFLICTING_OVERLOADS!>fun Nested()<!> {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, nestedClass, primaryConstructor, propertyDeclaration */

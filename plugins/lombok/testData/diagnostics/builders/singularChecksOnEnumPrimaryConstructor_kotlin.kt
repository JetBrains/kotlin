// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-89739
// WITH_STDLIB

import lombok.Builder
import lombok.Singular

enum class Kind <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor(@Singular("number") val numbers: IntArray) {
    A(IntArray(0));
}

enum class OtherKind {
    B(IntArray(0));

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!>
    constructor(@Singular("number") numbers: IntArray)
}

enum class WithFactory(val numbers: IntArray) {
    C(IntArray(0));

    companion object {
        @Builder fun create(<!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> numbers: IntArray): WithFactory = C
    }
}

/* GENERATED_FIR_TAGS: enumDeclaration, enumEntry, primaryConstructor, propertyDeclaration, secondaryConstructor,
stringLiteral */

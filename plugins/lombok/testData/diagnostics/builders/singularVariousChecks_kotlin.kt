// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-89739
// WITH_STDLIB

import lombok.Builder
import lombok.Singular

class PrimaryConstructorBuilder @Builder constructor(
    <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> val promoted: IntArray,
    <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("other")<!> notPromoted: IntArray,
)

@Builder
class ClassLevelBuilder(
    <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> val promoted: IntArray,
    <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("other")<!> notPromoted: IntArray,
)

// Nothing to report on '@Singular' for non-builder properties.
class NoBuilder(@Singular("number") val promoted: IntArray) {
    @Singular("other") var body: IntArray = IntArray(0)
}

// Nothing to report on '@Singular' for non-builder property.
class SecondaryConstructorBuilder(@Singular("number") val promoted: IntArray) {
    @Builder
    constructor(<!UNSUPPORTED_SINGULAR_TYPE!>@Singular("other")<!> others: IntArray, flag: Boolean) : this(others)
}

/* GENERATED_FIR_TAGS: classDeclaration, integerLiteral, primaryConstructor, propertyDeclaration, secondaryConstructor,
stringLiteral */

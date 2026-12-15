// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-90154
// WITH_STDLIB
// FIR_DUMP

import lombok.Builder
import lombok.Singular

// Neither the secondary constructor nor the member function is a builder: the class-level builder builds out of
// the primary constructor, so a default argument of a `@Singular` parameter elsewhere has nothing to do with it.
@Builder
class ClassBuilderWithOtherFunctions(val items: List<String>) {
    constructor(@Singular("other") others: List<String> = <!BUILDER_WILL_IGNORE_DEFAULT_ARGUMENT!>listOf("a")<!>, flag: Boolean) : this(others)

    fun process(@Singular("value") values: List<String> = <!BUILDER_WILL_IGNORE_DEFAULT_ARGUMENT!>listOf("b")<!>) {}
}

// A constructor-level builder: properties declared in the class body are not builder fields.
class ConstructorBuilderWithBodyProperties @Builder constructor(val id: Int) {
    <!BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY!>@Builder.Default<!>
    val name: String = "x"

    <!BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY!>@Singular("tag")<!>
    val tags: List<String> = emptyList()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, primaryConstructor, propertyDeclaration,
secondaryConstructor, stringLiteral */

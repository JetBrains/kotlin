// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-90154
// WITH_STDLIB

import lombok.Builder
import lombok.Singular

// A class-level builder builds out of the primary constructor only: the parameters of a secondary constructor
// or of a member function are not builder fields, so '@Singular' on them has no effect and is not checked.
@Builder
class ClassBuilderWithNonBuilderFunctions(val items: List<String>) {
    constructor(<!CANNOT_SINGULARIZE_NAME!>@Singular<!> sheep: List<String>, <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> numbers: IntArray, flag: Boolean) : this(sheep)

    fun process(<!CANNOT_SINGULARIZE_NAME!>@Singular<!> sheep: List<String>, <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> numbers: IntArray) {}

    fun withDefaults(@Singular("value") values: List<String> = <!BUILDER_WILL_IGNORE_DEFAULT_ARGUMENT!>listOf("a")<!>) {}
}

// The same declarations are checked as soon as they are builders themselves.
@Builder
class ClassBuilderWithBuilderFunctions(val items: List<String>) {
    @Builder(builderClassName = "SecondaryBuilder", builderMethodName = "secondaryBuilder")
    constructor(
        <!CANNOT_SINGULARIZE_NAME!>@Singular<!> sheep: List<String>,
        <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> numbers: IntArray,
        flag: Boolean,
    ) : this(sheep)

    @Builder(builderClassName = "ProcessBuilder", builderMethodName = "processBuilder")
    fun process(<!CANNOT_SINGULARIZE_NAME!>@Singular<!> sheep: List<String>, <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> numbers: IntArray) {}

    @Builder(builderClassName = "DefaultsBuilder", builderMethodName = "defaultsBuilder")
    fun withDefaults(@Singular("value") values: List<String> = <!BUILDER_WILL_IGNORE_DEFAULT_ARGUMENT!>listOf("a")<!>) {}
}

// The primary constructor of a class-level builder is still checked.
@Builder
class PrimaryConstructorStillChecked(
    <!CANNOT_SINGULARIZE_NAME!>@Singular<!> val sheep: List<String>,
    <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("number")<!> val numbers: IntArray,
    @Singular("value") val values: List<String> = <!BUILDER_WILL_IGNORE_DEFAULT_ARGUMENT!>listOf("a")<!>,
)

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, primaryConstructor, propertyDeclaration,
secondaryConstructor, stringLiteral */

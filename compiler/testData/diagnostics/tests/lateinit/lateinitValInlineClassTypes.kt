// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +LateinitVals
// WITH_STDLIB

@JvmInline
value class Wrapper(val text: String)

class Holder {
    <!INAPPLICABLE_LATEINIT_MODIFIER!>lateinit<!> val unsigned: UInt
    <!INAPPLICABLE_LATEINIT_MODIFIER!>lateinit<!> val wrapper: Wrapper
    <!INAPPLICABLE_LATEINIT_MODIFIER!>lateinit<!> val nullableWrapper: Wrapper?
}

/* GENERATED_FIR_TAGS: classDeclaration, nullableType, primaryConstructor, propertyDeclaration */

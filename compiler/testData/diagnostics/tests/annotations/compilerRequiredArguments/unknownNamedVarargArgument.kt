// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// ISSUE: KT-92575

@Target(<!NAMED_PARAMETER_NOT_FOUND!>x<!> = AnnotationTarget.FIELD)
annotation class UnknownName

@Target(<!NAMED_PARAMETER_NOT_FOUND!>x<!> = AnnotationTarget.VALUE_PARAMETER, <!MIXING_NAMED_AND_POSITIONAL_ARGUMENTS!>AnnotationTarget.FIELD<!>)
annotation class PositionalAfterUnknownName

class C {
    <!WRONG_ANNOTATION_TARGET!>@UnknownName<!>
    val a = 1

    <!WRONG_ANNOTATION_TARGET!>@PositionalAfterUnknownName<!>
    val b = 1
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, integerLiteral, propertyDeclaration */

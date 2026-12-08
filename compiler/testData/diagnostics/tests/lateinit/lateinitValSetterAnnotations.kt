// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +LateinitVals
// FIR_DUMP

annotation class Ann

@set:Ann
@setparam:Ann
lateinit val setterAndParameter: String

@Ann
@set:Ann
lateinit val propertyAndSetter: String

@set:Ann
lateinit val withPrivateSetter: String
    private set

@setparam:Ann
lateinit val parameterWithPrivateSetter: String
    private set

class Foo {
    @set:Ann
    @setparam:Ann
    lateinit val setterAndParameter: String

    @set:Ann
    lateinit val withPrivateSetter: String
        private set

    <!ANNOTATION_TARGETS_NON_EXISTENT_ACCESSOR!>@get:Ann<!>
    <!ANNOTATION_TARGETS_NON_EXISTENT_ACCESSOR!>@set:Ann<!>
    private lateinit val privateProperty: String
}

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetPropertySetter,
annotationUseSiteTargetSetterParameter, classDeclaration, propertyDeclaration */

// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +LateinitVals
// FIR_DUMP

annotation class Ann

@set:Ann
<!REPEATED_ANNOTATION!>@setparam:Ann<!>
lateinit val setterAndParameter: String

@Ann
<!REPEATED_ANNOTATION!>@set:Ann<!>
lateinit val propertyAndSetter: String

<!REPEATED_ANNOTATION!>@set:Ann<!>
lateinit val withPrivateSetter: String
    private set

<!REPEATED_ANNOTATION!>@setparam:Ann<!>
lateinit val parameterWithPrivateSetter: String
    private set

class Foo {
    @set:Ann
    <!REPEATED_ANNOTATION!>@setparam:Ann<!>
    lateinit val setterAndParameter: String

    <!REPEATED_ANNOTATION!>@set:Ann<!>
    lateinit val withPrivateSetter: String
        private set

    <!ANNOTATION_TARGETS_NON_EXISTENT_ACCESSOR!>@get:Ann<!>
    @set:Ann
    private lateinit val privateProperty: String
}

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetPropertySetter,
annotationUseSiteTargetSetterParameter, classDeclaration, propertyDeclaration */

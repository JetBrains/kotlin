// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +LateinitVals
// WITH_STDLIB

import kotlin.concurrent.Volatile

<!VOLATILE_ON_VALUE, WRONG_ANNOTATION_TARGET!>@Volatile<!>
lateinit val topLevelVolatile: String

<!INAPPLICABLE_JVM_FIELD, WRONG_ANNOTATION_TARGET!>@JvmField<!>
lateinit val topLevelJvmField: String

<!WRONG_ANNOTATION_TARGET!>@Transient<!>
lateinit val topLevelTransient: String

class Holder {
    <!VOLATILE_ON_VALUE, WRONG_ANNOTATION_TARGET!>@Volatile<!>
    lateinit val volatile: String

    <!INAPPLICABLE_JVM_FIELD, WRONG_ANNOTATION_TARGET!>@JvmField<!>
    lateinit val jvmField: String

    <!WRONG_ANNOTATION_TARGET!>@Transient<!>
    lateinit val transient: String
}

/* GENERATED_FIR_TAGS: classDeclaration, lateinit, propertyDeclaration */

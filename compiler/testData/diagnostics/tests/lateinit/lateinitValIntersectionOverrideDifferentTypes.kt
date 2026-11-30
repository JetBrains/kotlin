// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +LateinitVals
// ISSUE: KT-92128

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: CharSequence
}

<!LATEINIT_VAL_OVERRIDDEN_BY_VAL!>abstract <!PROPERTY_TYPE_MISMATCH_ON_INHERITANCE!>class ClassFirst<!> : Base(), Named<!>

<!LATEINIT_VAL_OVERRIDDEN_BY_VAL!>abstract <!PROPERTY_TYPE_MISMATCH_ON_INHERITANCE!>class InterfaceFirst<!> : Named, Base()<!>

fun test(a: ClassFirst, b: InterfaceFirst) {
    a.<!VAL_REASSIGNMENT!>value<!> = ""
    b.<!VAL_REASSIGNMENT!>value<!> = ""
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, functionDeclaration, interfaceDeclaration, propertyDeclaration,
stringLiteral */

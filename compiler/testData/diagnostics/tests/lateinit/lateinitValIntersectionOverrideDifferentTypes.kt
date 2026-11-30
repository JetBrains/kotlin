// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +LateinitVals
// ISSUE: KT-92128

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: CharSequence
}

abstract <!PROPERTY_TYPE_MISMATCH_ON_INHERITANCE!>class ClassFirst<!> : Base(), Named

abstract <!PROPERTY_TYPE_MISMATCH_ON_INHERITANCE!>class InterfaceFirst<!> : Named, Base()

fun test(a: ClassFirst, b: InterfaceFirst) {
    a.value = ""
    b.value = ""
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, functionDeclaration, interfaceDeclaration, propertyDeclaration,
stringLiteral */

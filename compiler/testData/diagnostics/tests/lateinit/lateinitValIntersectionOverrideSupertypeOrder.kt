// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +LateinitVals
// ISSUE: KT-92128

interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

class ClassFirst : Base(), Named

class InterfaceFirst : Named, Base()

fun test(a: ClassFirst, b: InterfaceFirst) {
    a.value = ""
    b.value = ""
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, functionDeclaration, interfaceDeclaration, propertyDeclaration,
stringLiteral */

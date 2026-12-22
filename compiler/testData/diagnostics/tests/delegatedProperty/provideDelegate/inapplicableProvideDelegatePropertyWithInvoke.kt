// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-93005

class WrongArgumentCount {
    val provideDelegate: (String) -> String = { it }
    operator fun getValue(x: Any?, y: Any?): Int = 0
}

class WrongArgumentTypes {
    val provideDelegate: (String, String) -> String = { _, _ -> "" }
    operator fun getValue(x: Any?, y: Any?): Int = 0
}

class NotInvokable {
    val provideDelegate: String = ""
    operator fun getValue(x: Any?, y: Any?): Int = 0
}

fun test() {
    val a by WrongArgumentCount()
    val b by WrongArgumentTypes()
    val c by NotInvokable()
    a.inc()
    b.inc()
    c.inc()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionalType, integerLiteral, lambdaLiteral,
localProperty, nullableType, propertyDeclaration, propertyDelegate, stringLiteral */

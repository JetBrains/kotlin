// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class MyError

class A {
    fun suspend(block: () -> Unit): String = ""
}

fun test(a: A | MyError, nullable: A?) {
    a|.<!MODIFIER_FORM_FOR_NON_BUILT_IN_SUSPEND!>suspend<!> { }
    nullable?.<!MODIFIER_FORM_FOR_NON_BUILT_IN_SUSPEND!>suspend<!> { }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionalType, lambdaLiteral, nullableType, safeCall,
stringLiteral */

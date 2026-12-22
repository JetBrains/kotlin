// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92950

fun g(x: Any = fun <T : Any> <!ANONYMOUS_FUNCTION_WITH_NAME!>a<!>() = 0) {}

/* GENERATED_FIR_TAGS: functionDeclaration, integerLiteral, localFunction, typeConstraint, typeParameter */

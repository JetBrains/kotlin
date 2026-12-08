// RUN_PIPELINE_TILL: CODEGEN

fun test() {
    <!NO_TAIL_CALLS_FOUND!>tailrec<!> fun() {}
}

/* GENERATED_FIR_TAGS: anonymousFunction, functionDeclaration */

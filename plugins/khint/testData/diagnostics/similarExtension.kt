// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

fun test(names: List<String>) {
    names.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>frist<!>()
    names.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>jointToString<!>()
}

/* GENERATED_FIR_TAGS: functionDeclaration */

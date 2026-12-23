// MODULE: context

// FILE: context.kt
val topLevel = 1

fun test(parameter: Int) {
    val local = 2
    <caret_context>call(local)
}

fun call(value: Int) {}


// MODULE: main
// MODULE_KIND: CodeFragment
// CONTEXT_MODULE: context

// FILE: fragment.kt
// CODE_FRAGMENT_KIND: BLOCK
// CODE_FRAGMENT_FOREIGN_VALUE: foo_DebugLabel(Ljava/lang/String;)
val fragmentLocal = 3
call(topLevel + parameter + local + fragmentLocal + foo_DebugLabel.length)

// ISSUE: KT-92296

@Deprecated("Use 'bar()' instead", replaceWith = <expr>ReplaceWith("bar()")</expr>)
fun foo() {}

fun bar() {}
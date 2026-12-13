// ISSUE: KT-92284
// LANGUAGE: +ContextParameters
@Target(AnnotationTarget.TYPE)
annotation class Tag(val n: Int)

fun f(block: context(@Tag(<expr>1 + 2</expr>) String) () -> Unit) {}

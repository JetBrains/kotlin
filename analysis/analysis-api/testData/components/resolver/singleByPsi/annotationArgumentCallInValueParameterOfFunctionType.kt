// ISSUE: KT-92284
@Target(AnnotationTarget.TYPE)
annotation class Tag(val n: Int)

fun f(block: (@Tag(<expr>1 + 2</expr>) String) -> Unit) {}

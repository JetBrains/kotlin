@Target(AnnotationTarget.TYPE)
annotation class A

class Box<T>

fun test(lower: <expr>Box<List<String>></expr>, upper: <expr_upper>Box<List<@A String>?></expr_upper>) {}

// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class Anno(val position: String)

const val prop = "str"

error class E

fun foo(): @Anno("u $prop") (@Anno("p $prop") String | @Anno("e $prop") E) = ""

fun im<caret>pl() = foo()

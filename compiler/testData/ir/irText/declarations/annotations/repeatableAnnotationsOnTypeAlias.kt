@Target(AnnotationTarget.TYPE)
@Repeatable
annotation class R(val v: Int)

typealias AnnotatedString = @R(1) String
typealias RepeatedOnAlias = @R(1) @R(1) String

fun annotatedUse(): @R(2) AnnotatedString = ""
fun repeatedAtUse(): @R(2) @R(3) AnnotatedString = ""
fun sameArguments(): @R(1) AnnotatedString = ""
fun repeatedOnAlias(): @R(2) RepeatedOnAlias = ""

// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class Anno(val value: String)

error class NotFound

fun fi<caret>nd(): @Anno("union") (@Anno("primary") String | @Anno("error") NotFound) = ""

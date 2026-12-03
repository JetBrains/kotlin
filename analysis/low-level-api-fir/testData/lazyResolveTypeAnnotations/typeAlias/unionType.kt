// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class Anno(val position: String)

const val prop = "str"

error class E

typealias U<caret> = @Anno("p $prop") String | @Anno("e $prop") E

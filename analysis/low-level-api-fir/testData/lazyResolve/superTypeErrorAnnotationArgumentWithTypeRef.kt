@Target(AnnotationTarget.TYPE)
annotation class Ann(val values: Array<String>)

interface I

// `@all:[...]` is an error annotation call
class Resolve<caret>Me : @all:[Ann(arrayOf<String>())] I

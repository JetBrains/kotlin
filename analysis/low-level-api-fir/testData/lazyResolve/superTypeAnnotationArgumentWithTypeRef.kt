@Target(AnnotationTarget.TYPE)
annotation class Ann(val values: Array<String>)

interface I

class Resolve<caret>Me : @Ann(arrayOf<String>()) I

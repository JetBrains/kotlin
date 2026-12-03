// LANGUAGE: +RichErrors
// LOOK_UP_FOR_ELEMENT_OF_TYPE: KtAnnotationEntry
@Target(AnnotationTarget.TYPE)
annotation class Anno(val i: Int)

error class E

fun f(): <expr>@Anno(1)</expr> String | E = ""

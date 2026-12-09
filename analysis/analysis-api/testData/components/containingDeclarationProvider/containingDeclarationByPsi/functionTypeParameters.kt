// ISSUE: KT-92284
// LANGUAGE: +ContextParameters
@Target(AnnotationTarget.TYPE)
annotation class Tag(val n: Int)

fun valueParameter(block: (@Tag(run { 1 }) String) -> Unit) {}

fun namedContextParameter(block: context(s: @Tag(run { 1 }) String) () -> Unit) {}

fun contextParameter(block: context(@Tag(run { 1 }) String) () -> Unit) {}

fun anonymousObject(block: (@Tag(object { val n = 1 }.n) String) -> Unit) {}

fun <T> List<T>.withParameter(index: Int) {}
fun <T> List<T>.withParameterOfTypeParameter(element: T) {}
fun <T> List<T>.withDefaultValue(element: T? = null) {}
fun <T> List<T>.withVararg(vararg elements: T) {}
// `R` can't be inferred from the receiver, so the substitutor maps it to an error type, which IntelliJ IDEA renders as `R`
fun <T, R> List<T>.withTypeParameterOnlyInParameter(transform: (T) -> R) {}

fun test(list: List<String>) {
    list.<caret>
}

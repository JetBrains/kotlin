// LANGUAGE: +RichErrors
@Target(AnnotationTarget.TYPE)
annotation class Anno

error class NotFound
error object AccessDenied

typealias Errors = NotFound | AccessDenied
typealias Result<T> = T | Errors

interface UnionTypes {
    fun returnType(): String | NotFound
    fun parameter(value: String | NotFound | AccessDenied)
    fun nullablePrimaryType(value: String? | NotFound)
    fun nullableUnion(value: (String | NotFound)?)
    fun errorTypes(value: NotFound | AccessDenied)
    fun nullableErrorTypes(value: (NotFound | AccessDenied)?)
    fun typeArgument(value: List<String | NotFound>)
    fun functionTypeComponent(value: (() -> Unit) | NotFound)
    fun nullableFunctionTypeComponent(value: (() -> Unit)? | NotFound)
    fun suspendFunctionTypeComponent(value: (suspend () -> Unit) | NotFound)
    fun functionTypeParameter(value: (String | NotFound) -> Unit)
    fun functionTypeReturnType(value: () -> String | NotFound)
    fun functionTypeReceiver(value: (String | NotFound).() -> Unit)

    // The legacy renderer doesn't parenthesize declaration receivers of any kind
    fun (String | NotFound).receiver()
    val (String | NotFound).receiverProperty: Int
    fun annotatedUnion(value: @Anno (String | NotFound))
    fun annotatedComponents(value: @Anno String | @Anno NotFound)
    fun alias(value: Errors, generic: Result<String>)
    fun varargParameter(vararg values: String | NotFound)
    fun <T : NonError?, E : RichError> typeParameters(value: T | E)
    fun <T : String | NotFound> bound(value: T)
    fun <T : NonError?> definitelyNotNull(value: T & Any | NotFound)
}

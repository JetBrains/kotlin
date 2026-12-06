// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

class User(val name: String)

typealias Errors = NotFound | AccessDenied

fun find(id: Int): User | NotFound = NotFound()
fun implicitUnion(id: Int) = find(id)
fun implicitErrorSafeCall(id: Int) = find(id)|.name
fun implicitErrors(flag: Boolean) = if (flag) NotFound() else AccessDenied
fun aliased(): User | Errors = AccessDenied
fun (User | NotFound).extension() = this
val property: User? | NotFound = null
val implicitProperty = find(1)
fun <T : NonError?, E : RichError> generic(value: T | E) = value
fun lambda() = { find(1) }

// LANGUAGE: +RichErrors
error class NotFound(val id: Int)
error object AccessDenied

typealias Errors = NotFound | AccessDenied

class User(var name: String) {
    fun rename(newName: String): User | AccessDenied = User(newName)
}

fun find(id: Int): User | NotFound = NotFound(id)

fun test(id: Int): String | Errors {
    val renamed = find(id)|.rename("")
    return when (renamed) {
        is User -> renamed.name
        is NotFound -> renamed
        AccessDenied -> AccessDenied
    }
}

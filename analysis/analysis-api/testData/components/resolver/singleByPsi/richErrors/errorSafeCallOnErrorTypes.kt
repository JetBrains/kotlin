// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

class User(var name: String) {
    fun rename(newName: String): User | AccessDenied = User(newName)
}

fun find(id: Int): User | NotFound = NotFound()

fun test(errors: NotFound | AccessDenied) {
    errors|.<expr>toString()</expr>
}

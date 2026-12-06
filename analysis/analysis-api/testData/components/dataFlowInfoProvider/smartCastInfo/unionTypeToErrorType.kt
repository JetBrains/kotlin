// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

class User(var name: String) {
    fun rename(newName: String): User | AccessDenied = User(newName)
}

fun find(id: Int): User | NotFound = NotFound()

fun test() {
    val user = find(1)
    if (user is RichError) {
        <expr>user</expr>.toString()
    }
}

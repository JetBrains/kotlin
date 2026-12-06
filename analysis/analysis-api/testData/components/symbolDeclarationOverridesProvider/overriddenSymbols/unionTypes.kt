// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

interface Repository {
    fun find(id: Int | NotFound): String | NotFound | AccessDenied
}

class RepositoryImpl : Repository {
    override fun fi<caret>nd(id: Int | NotFound): String | NotFound = ""
}

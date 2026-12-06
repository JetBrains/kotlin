// LANGUAGE: +RichErrors
error class NotFound

interface Repository {
    fun fi<caret>nd(): List<String | NotFound>
}

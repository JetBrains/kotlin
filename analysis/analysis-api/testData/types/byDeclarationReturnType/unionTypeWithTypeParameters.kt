// LANGUAGE: +RichErrors
interface Repository {
    fun <T : NonError?, E : RichError> fi<caret>nd(): T | E
}

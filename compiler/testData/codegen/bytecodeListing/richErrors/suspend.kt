// LANGUAGE: +RichErrors

class C {
    suspend fun foo(): Int | RichError = 42
}

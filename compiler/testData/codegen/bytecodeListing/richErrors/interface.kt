// LANGUAGE: +RichErrors

interface A<T> {
    fun foo(x: T)
    fun bar(x: List<T>)
    fun baz(x: Int | RichError) {}
}

interface B : A<Int | RichError> {
    override fun foo(x: Int | RichError)
    override fun bar(x: List<Int | RichError>)
}

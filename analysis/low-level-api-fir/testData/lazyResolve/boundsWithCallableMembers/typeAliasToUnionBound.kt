// LANGUAGE: +RichErrors
error class E

interface Base {
    fun baseFunction() = 1
}

interface A : Base {
    val property get() = ""
}

typealias AE = A | E

fun <T<caret> : AE> test(t: T) {}

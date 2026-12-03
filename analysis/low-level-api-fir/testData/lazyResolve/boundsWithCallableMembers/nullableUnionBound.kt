// LANGUAGE: +RichErrors
error class E

interface Base {
    fun baseFunction() = 1
}

interface A : Base {
    val property get() = ""
}

fun <T<caret> : (A | E)?> test(t: T) {}

// LANGUAGE: +RichErrors
interface A

error class E

fun <T : A | E> f<caret>(a: String | E, b: (String | E)?, c: List<String | E>): A | E = E()

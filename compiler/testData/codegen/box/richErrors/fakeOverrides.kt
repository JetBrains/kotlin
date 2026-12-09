// LANGUAGE: +RichErrors
// DUMP_IR

interface Reader<T> {
    fun read(x: T | RichError)
}

fun interface StringReader : Reader<String> {
    override fun read(x: String | RichError)
}

error class Err

var result = ""

fun box(): String {
    val reader = StringReader { if (it is String) result += it }
    reader.read("O")
    reader.read(Err())
    reader.read("K")
    return result
}

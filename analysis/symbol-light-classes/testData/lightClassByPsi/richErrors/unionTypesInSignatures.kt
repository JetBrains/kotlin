// LANGUAGE: +RichErrors
// LIBRARY_PLATFORMS: JVM
package test

error class NotFound

error object AccessDenied

typealias Errors = NotFound | AccessDenied

class UnionTypesInSignatures(val property: String | NotFound, var nullableProperty: Int? | NotFound) {
    fun primitive(p: Int | NotFound): Int | NotFound = p

    fun nullable(p: String? | NotFound): (String | NotFound)? = p

    fun errors(p: NotFound | AccessDenied): Errors = p

    fun typeArgument(p: List<String | NotFound>): Map<String, Int | NotFound> = TODO()

    fun functionType(p: (String | NotFound) -> Int | NotFound) {}

    fun (String | NotFound).receiver() {}

    fun varargParameter(vararg p: String | NotFound) {}

    suspend fun suspendFunction(): String | NotFound = ""

    @JvmOverloads
    fun defaultValue(p: String | NotFound = NotFound()) {}
}

fun topLevel(p: String | NotFound): String | NotFound = p

// DECLARATIONS_NO_LIGHT_ELEMENTS: UnionTypesInSignaturesKt.class[Errors]

// LANGUAGE: +RichErrors
package test

error class Simple

error object SimpleObject

internal error class WithMembers(val code: Int, private val details: String) {
    val description: String get() = details

    fun describe(): Int = code
}

error class WithExplicitSupertype : RichError()

error object ObjectWithExplicitSupertype : RichError()

typealias RichErrorAlias = RichError

error class WithAliasedSupertype : RichErrorAlias()

class Outer {
    error class Nested

    error object NestedObject
}

// LANGUAGE: +RichErrors
package test

error class NotFound(val id: Int)

error object AccessDenied

error class WithExplicitMembers {
    override fun toString(): String = ""
}

class Outer {
    error class Nested

    private error object NestedObject
}

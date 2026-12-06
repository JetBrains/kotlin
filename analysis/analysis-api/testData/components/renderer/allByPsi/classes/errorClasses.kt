// LANGUAGE: +RichErrors
error class NotFound(val id: Int)

error object AccessDenied

class Outer {
    error class Nested

    private error object NestedObject
}

// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun <T : NonError?> test(value: String | NotFound, errors: NotFound | AccessDenied, generic: T | NotFound, nullable: (String | NotFound)?) {
    @Denotable("kotlin.String | NotFound") value
    @Denotable("NotFound | AccessDenied") errors
    @Denotable("T | NotFound") generic
    @Denotable("kotlin.String? | NotFound") nullable
    @Denotable("NotFound") NotFound()
    @Denotable("AccessDenied") AccessDenied
    if (value is RichError) {
        @Nondenotable("kotlin.RichError & (kotlin.String | NotFound)") value
    }
}

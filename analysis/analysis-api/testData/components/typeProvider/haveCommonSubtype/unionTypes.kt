// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

fun test(value: String | NotFound, other: Int | NotFound, errors: NotFound | AccessDenied, nullable: String? | NotFound, nullableInt: Int?) {
    typesHaveCommonSubtype(value, "")
    typesHaveCommonSubtype(value, NotFound())
    typesHaveCommonSubtype(value, other)
    typesHaveCommonSubtype(value, errors)
    typesHaveCommonSubtype(nullable, nullableInt)

    typesHaveNoCommonSubtype(value, 1)
    typesHaveNoCommonSubtype(value, AccessDenied)
    typesHaveNoCommonSubtype(errors, "")
    typesHaveNoCommonSubtype(NotFound(), AccessDenied)
}

// LANGUAGE: +RichErrors
error class NotFound
error object AccessDenied

class User

val User.access: AccessDenied
    get() = AccessDenied

fun che<caret>ck(user: User | NotFound) = user|.access

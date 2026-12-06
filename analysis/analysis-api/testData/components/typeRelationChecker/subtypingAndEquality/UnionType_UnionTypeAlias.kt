// LANGUAGE: +RichErrors
package test

error class NotFound
error object AccessDenied

class User

typealias Result = User | NotFound | AccessDenied

fun test(v1: User | NotFound | AccessDenied, v2: Result) {
    v<caret_type1>1
    v<caret_type2>2
}

// ARE_EQUAL: true
// ARE_EQUAL_LENIENT: true
// IS_SUBTYPE: true
// IS_SUBTYPE_LENIENT: true

// SUPERCLASS_ID: test/Result
// IS_CLASS_SUBTYPE: true
// IS_CLASS_SUBTYPE_LENIENT: true

// LANGUAGE: +RichErrors
package test

error class NotFound
error object AccessDenied

class User

fun test(v1: User | NotFound | AccessDenied, v2: User | AccessDenied | NotFound) {
    v<caret_type1>1
    v<caret_type2>2
}

// KT-92211: union types that differ only in the order of their error types should be equal
// ARE_EQUAL: false
// ARE_EQUAL_LENIENT: false
// IS_SUBTYPE: true
// IS_SUBTYPE_LENIENT: true

// SUPERCLASS_ID: test/User
// IS_CLASS_SUBTYPE: false
// IS_CLASS_SUBTYPE_LENIENT: false

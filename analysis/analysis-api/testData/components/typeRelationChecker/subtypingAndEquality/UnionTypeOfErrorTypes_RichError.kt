// LANGUAGE: +RichErrors
package test

error class NotFound
error object AccessDenied

class User

fun test(v1: NotFound | AccessDenied, v2: RichError) {
    v<caret_type1>1
    v<caret_type2>2
}

// ARE_EQUAL: false
// ARE_EQUAL_LENIENT: false
// IS_SUBTYPE: true
// IS_SUBTYPE_LENIENT: true

// SUPERCLASS_ID: kotlin/RichError
// IS_CLASS_SUBTYPE: true
// IS_CLASS_SUBTYPE_LENIENT: true

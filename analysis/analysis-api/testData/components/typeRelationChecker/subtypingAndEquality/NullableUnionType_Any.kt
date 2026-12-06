// LANGUAGE: +RichErrors
package test

error class NotFound
error object AccessDenied

class User

fun test(v1: User? | NotFound, v2: Any) {
    v<caret_type1>1
    v<caret_type2>2
}

// ARE_EQUAL: false
// ARE_EQUAL_LENIENT: false
// IS_SUBTYPE: false
// IS_SUBTYPE_LENIENT: false

// SUPERCLASS_ID: kotlin/Any
// IS_CLASS_SUBTYPE: true
// IS_CLASS_SUBTYPE_LENIENT: true

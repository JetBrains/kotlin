// LANGUAGE: +RichErrors
error class NotFound

typealias Result = String | NotFound

fun test(value: Res<caret>ult) {}

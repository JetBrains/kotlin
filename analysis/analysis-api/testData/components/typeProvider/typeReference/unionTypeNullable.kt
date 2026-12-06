// LANGUAGE: +RichErrors
error class NotFound

fun test(value: (String <caret>| NotFound)?) {}

// LANGUAGE: +RichErrors
// LOOK_UP_FOR_ELEMENT_OF_TYPE: KtTypeReference
error class Foo

typealias Res = String | Foo

fun foo(p: <expr>Res</expr>) {}

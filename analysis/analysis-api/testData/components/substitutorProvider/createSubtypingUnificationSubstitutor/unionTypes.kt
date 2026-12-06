// LANGUAGE: +RichErrors
// WITH_STDLIB
error class NotFound

fun <A> rightTypes(rightType1: List<A | NotFound>) {
    rightType<caret_1_right>1
}

fun leftTypes(leftType1: List<String | NotFound>) {
    leftType<caret_1_left>1
}

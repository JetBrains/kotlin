package test

fun third(): Int {
    val unused = first()
    return unresolvedInFirst() + missingInThird
}

fun syntaxError( = 1

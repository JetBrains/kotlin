// ISSUE: KT-90257

fun test(x: Char?): String =
    when (x) {
        null -> "null"
        'a' -> "a"
        'b' -> "b"
        'c' -> "c"
        else -> "else"
    }

// 1 TABLESWITCH
// 0 LOOKUPSWITCH
// 1 IFNULL
// 1 charValue
// 0 IF_ICMPNE
// 0 areEqual

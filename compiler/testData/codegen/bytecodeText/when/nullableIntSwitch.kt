// ISSUE: KT-90257

fun withNullBranch(x: Int?): String =
    when (x) {
        null -> "null"
        1 -> "one"
        2 -> "two"
        3 -> "three"
        else -> "else"
    }

fun withoutNullBranch(x: Int?): String =
    when (x) {
        1 -> "one"
        2 -> "two"
        3 -> "three"
        else -> "else"
    }

// 2 TABLESWITCH
// 0 LOOKUPSWITCH
// 2 IFNULL
// 2 intValue
// 0 IF_ICMPNE
// 0 areEqual

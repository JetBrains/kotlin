// ISSUE: KT-90257

fun duplicatedNull(x: Int?): String =
    when (x) {
        null -> "null"
        1 -> "one"
        null -> "unreachable"
        2 -> "two"
        3 -> "three"
        else -> "else"
    }

fun sharedNullBranch(x: Int?): String =
    when (x) {
        null, 1 -> "null or one"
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
// 0 unreachable

// ISSUE: KT-16471, KT-90257

fun test(s: String?): String =
    when (s?.length) {
        null -> "null"
        0 -> "empty"
        1 -> "one"
        2 -> "two"
        else -> "long"
    }

// One IFNULL comes from the safe call, the other one from the switch.
// 1 TABLESWITCH
// 2 IFNULL
// 1 intValue
// 0 IF_ICMPNE
// 0 areEqual

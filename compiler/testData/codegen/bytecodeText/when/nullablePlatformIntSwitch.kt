// ISSUE: KT-90257
// FILE: J.java

public class J {
    public static Integer get(int x) {
        return x < 0 ? null : x;
    }
}

// FILE: test.kt

fun withNullBranch(x: Int): String =
    when (J.get(x)) {
        null -> "null"
        1 -> "one"
        2 -> "two"
        3 -> "three"
        else -> "else"
    }

fun withoutNullBranch(x: Int): String =
    when (J.get(x)) {
        1 -> "one"
        2 -> "two"
        3 -> "three"
        else -> "else"
    }

// 2 TABLESWITCH
// 2 IFNULL
// 2 intValue
// 0 IF_ICMPNE
// 0 areEqual

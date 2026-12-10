// TARGET_BACKEND: JVM
// ISSUE: KT-90257
// FILE: J.java

public class J {
    public static Integer get(int x) {
        return x < 0 ? null : x;
    }

    public static Character getChar(char c) {
        return c == '?' ? null : c;
    }
}

// FILE: test.kt

fun platformInt(x: Int): String =
    when (J.get(x)) {
        null -> "null"
        0 -> "zero"
        1 -> "one"
        2 -> "two"
        else -> "else"
    }

fun platformIntNoNullBranch(x: Int): String =
    when (J.get(x)) {
        0 -> "zero"
        1 -> "one"
        2 -> "two"
        else -> "else"
    }

fun platformChar(c: Char): String =
    when (J.getChar(c)) {
        null -> "null"
        'a' -> "a"
        'b' -> "b"
        'c' -> "c"
        else -> "else"
    }

fun box(): String {
    if (platformInt(-1) != "null") return "fail 1"
    if (platformInt(0) != "zero") return "fail 2"
    if (platformInt(2) != "two") return "fail 3"
    if (platformInt(3) != "else") return "fail 4"
    if (platformIntNoNullBranch(-1) != "else") return "fail 5"
    if (platformIntNoNullBranch(1) != "one") return "fail 6"
    if (platformIntNoNullBranch(5) != "else") return "fail 7"
    if (platformChar('?') != "null") return "fail 8"
    if (platformChar('b') != "b") return "fail 9"
    if (platformChar('z') != "else") return "fail 10"
    return "OK"
}

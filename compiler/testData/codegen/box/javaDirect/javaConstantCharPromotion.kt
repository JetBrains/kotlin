// TARGET_BACKEND: JVM
// ISSUE: KT-93452, KT-93469
// FILE: C.java
public class C {
    public static final int OVER_CHAR_RANGE = '\uffff' + 1;
    public static final int LARGE_INT = 'a' + 100000;
    public static final int CHAR_DIFFERENCE = 'a' - 'b';
    public static final int INVERTED_CHAR = ~'a';
    public static final int NEGATED_CHAR = -'a';
    public static final int NEGATED_BYTE = -(byte) 1;
    public static final String UNARY_PLUS = "" + +'a';
}

// FILE: test.kt
const val OVER_CHAR_RANGE = C.OVER_CHAR_RANGE
const val LARGE_INT = C.LARGE_INT
const val CHAR_DIFFERENCE = C.CHAR_DIFFERENCE
const val INVERTED_CHAR = C.INVERTED_CHAR
const val NEGATED_CHAR = C.NEGATED_CHAR
const val NEGATED_BYTE = C.NEGATED_BYTE
const val UNARY_PLUS = C.UNARY_PLUS

fun box(): String {
    val actual = listOf(OVER_CHAR_RANGE, LARGE_INT, CHAR_DIFFERENCE, INVERTED_CHAR, NEGATED_CHAR, NEGATED_BYTE, UNARY_PLUS)
    val expected = listOf(65536, 100097, -1, -98, -97, -1, "97")
    return if (actual == expected) "OK" else "FAIL: $actual"
}

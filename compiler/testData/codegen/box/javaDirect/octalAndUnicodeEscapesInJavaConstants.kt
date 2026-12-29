// TARGET_BACKEND: JVM
// ISSUE: KT-93453
// FILE: p/C.java
package p;

public class C {
    public static final String SPACE = "a\sb";
    public static final String OCTAL_TWO_DIGITS = "\400";
    public static final String OCTAL_MAX = "\377";
    public static final String OCTAL_THEN_DIGIT = "\18";
    public static final String MULTIPLE_U = "\uu0041\uuuu0042";
    public static final String ESCAPED_BACKSLASH = "\\u0041";
    public static final String TRANSLATED_FIRST = "\u005cn";
    public static final char CHAR = '\uu0041';
    public static final char QUOTE = '\u005c'';
    public static final char OCTAL_CHAR = '\377';
}

// FILE: test.kt
import p.C

const val SPACE = C.SPACE
const val OCTAL_TWO_DIGITS = C.OCTAL_TWO_DIGITS
const val OCTAL_MAX = C.OCTAL_MAX
const val OCTAL_THEN_DIGIT = C.OCTAL_THEN_DIGIT
const val MULTIPLE_U = C.MULTIPLE_U
const val ESCAPED_BACKSLASH = C.ESCAPED_BACKSLASH
const val TRANSLATED_FIRST = C.TRANSLATED_FIRST
const val CHAR = C.CHAR
const val QUOTE = C.QUOTE
const val OCTAL_CHAR = C.OCTAL_CHAR

fun box(): String {
    if (SPACE != "a b") return "FAIL SPACE: $SPACE"
    if (OCTAL_TWO_DIGITS != "\u00200") return "FAIL OCTAL_TWO_DIGITS: $OCTAL_TWO_DIGITS"
    if (OCTAL_MAX != "\u00ff") return "FAIL OCTAL_MAX: $OCTAL_MAX"
    if (OCTAL_THEN_DIGIT != "\u00018") return "FAIL OCTAL_THEN_DIGIT: $OCTAL_THEN_DIGIT"
    if (MULTIPLE_U != "AB") return "FAIL MULTIPLE_U: $MULTIPLE_U"
    if (ESCAPED_BACKSLASH != "\\u0041") return "FAIL ESCAPED_BACKSLASH: $ESCAPED_BACKSLASH"
    if (TRANSLATED_FIRST != "\n") return "FAIL TRANSLATED_FIRST: $TRANSLATED_FIRST"
    if (CHAR != 'A') return "FAIL CHAR: $CHAR"
    if (QUOTE != '\'') return "FAIL QUOTE: $QUOTE"
    if (OCTAL_CHAR != '\u00ff') return "FAIL OCTAL_CHAR: $OCTAL_CHAR"
    return "OK"
}

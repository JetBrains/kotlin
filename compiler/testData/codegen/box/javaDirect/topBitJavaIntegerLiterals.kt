// TARGET_BACKEND: JVM
// ISSUE: KT-93451
// FILE: p/C.java
package p;

public class C {
    public static final int HEX = 0xFFFFFFFF;
    public static final int BINARY = 0b10000000000000000000000000000000;
    public static final int OCTAL = 037777777777;
    public static final int DECIMAL_MIN = -2147483648;
    public static final long WIDENED = 0xFFFFFFFF;
    public static final long LONG_HEX = 0xFFFFFFFFFFFFFFFFL;
    public static final long LONG_MIN = -9223372036854775808L;
    public static final boolean NEGATIVE = 0x80000000 < 0;
}

// FILE: test.kt
import p.C

const val HEX = C.HEX
const val BINARY = C.BINARY
const val OCTAL = C.OCTAL
const val DECIMAL_MIN = C.DECIMAL_MIN
const val WIDENED = C.WIDENED
const val LONG_HEX = C.LONG_HEX
const val LONG_MIN = C.LONG_MIN
const val NEGATIVE = C.NEGATIVE

fun box(): String {
    if (HEX != -1) return "FAIL HEX: $HEX"
    if (BINARY != Int.MIN_VALUE) return "FAIL BINARY: $BINARY"
    if (OCTAL != -1) return "FAIL OCTAL: $OCTAL"
    if (DECIMAL_MIN != Int.MIN_VALUE) return "FAIL DECIMAL_MIN: $DECIMAL_MIN"
    if (WIDENED != -1L) return "FAIL WIDENED: $WIDENED"
    if (LONG_HEX != -1L) return "FAIL LONG_HEX: $LONG_HEX"
    if (LONG_MIN != Long.MIN_VALUE) return "FAIL LONG_MIN: $LONG_MIN"
    if (NEGATIVE != true) return "FAIL NEGATIVE: $NEGATIVE"
    return "OK"
}

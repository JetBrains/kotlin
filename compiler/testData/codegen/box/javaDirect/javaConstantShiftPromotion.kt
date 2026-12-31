// TARGET_BACKEND: JVM
// ISSUE: KT-93452
// FILE: p/C.java
package p;

public class C {
    public static final int LEFT = 1 << 33L;
    public static final int RIGHT = -8 >> 33L;
    public static final int UNSIGNED = -1 >>> 60L;
    public static final long LONG_LEFT = 1L << 33;
    public static final long LONG_UNSIGNED = -1L >>> 60;
    public static final int BYTE_LEFT = (byte) 1 << 33L;
}

// FILE: test.kt
import p.C

const val LEFT = C.LEFT
const val RIGHT = C.RIGHT
const val UNSIGNED = C.UNSIGNED
const val LONG_LEFT = C.LONG_LEFT
const val LONG_UNSIGNED = C.LONG_UNSIGNED
const val BYTE_LEFT = C.BYTE_LEFT

fun box(): String {
    if (LEFT != 2) return "FAIL LEFT: $LEFT"
    if (RIGHT != -4) return "FAIL RIGHT: $RIGHT"
    if (UNSIGNED != 15) return "FAIL UNSIGNED: $UNSIGNED"
    if (LONG_LEFT != 8589934592L) return "FAIL LONG_LEFT: $LONG_LEFT"
    if (LONG_UNSIGNED != 15L) return "FAIL LONG_UNSIGNED: $LONG_UNSIGNED"
    if (BYTE_LEFT != 2) return "FAIL BYTE_LEFT: $BYTE_LEFT"
    return "OK"
}

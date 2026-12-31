// TARGET_BACKEND: JVM
// ISSUE: KT-93469
// FILE: p/C.java
package p;

public class C {
    public static final int SELECTED = true ? 1 : 2;
    public static final int NESTED = SELECTED > 1 ? 10 : SELECTED == 1 ? 20 : 30;
    public static final String STRING = SELECTED > 0 ? "a" : "b";
    public static final String CHAR_WITH_SMALL_INT = "" + (true ? 'a' : 0);
    public static final boolean EQUAL = "a" == "a";
    public static final boolean NOT_EQUAL = "a" != "b";
}

// FILE: test.kt
import p.C

const val SELECTED = C.SELECTED
const val NESTED = C.NESTED
const val STRING = C.STRING
const val CHAR_WITH_SMALL_INT = C.CHAR_WITH_SMALL_INT
const val EQUAL = C.EQUAL
const val NOT_EQUAL = C.NOT_EQUAL

fun box(): String {
    if (SELECTED != 1) return "FAIL SELECTED: $SELECTED"
    if (NESTED != 20) return "FAIL NESTED: $NESTED"
    if (STRING != "a") return "FAIL STRING: $STRING"
    if (CHAR_WITH_SMALL_INT != "a") return "FAIL CHAR_WITH_SMALL_INT: $CHAR_WITH_SMALL_INT"
    if (EQUAL != true) return "FAIL EQUAL: $EQUAL"
    if (NOT_EQUAL != true) return "FAIL NOT_EQUAL: $NOT_EQUAL"
    return "OK"
}

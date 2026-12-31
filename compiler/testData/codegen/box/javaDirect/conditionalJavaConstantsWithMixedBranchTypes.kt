// TARGET_BACKEND: JVM
// ISSUE: KT-93469
// USE_PSI_JAVA_FACADE: false
// The type of a conditional expression depends on both branches (JLS 15.25.2), but the PSI constant evaluator returns
// the selected value without converting it to that type.
// FILE: C.java
public class C {
    public static final String CHAR_WITH_LARGE_INT = "" + (true ? 'a' : 100000);
    public static final String INT_WITH_DOUBLE = "" + (true ? 1 : 2.0);
}

// FILE: test.kt
const val CHAR_WITH_LARGE_INT = C.CHAR_WITH_LARGE_INT
const val INT_WITH_DOUBLE = C.INT_WITH_DOUBLE

fun box(): String {
    if (CHAR_WITH_LARGE_INT != "97") return "FAIL CHAR_WITH_LARGE_INT: $CHAR_WITH_LARGE_INT"
    if (INT_WITH_DOUBLE != "1.0") return "FAIL INT_WITH_DOUBLE: $INT_WITH_DOUBLE"
    return "OK"
}

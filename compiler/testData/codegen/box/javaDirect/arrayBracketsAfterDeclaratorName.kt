// TARGET_BACKEND: JVM
// ISSUE: KT-93454
// FILE: p/A.java
package p;

public class A {
    public int field[] = {1};
    public static final String NAMES[] = {"O", "K"};
    public int first[] = {2}, second = 3;
    public int[] mixed[] = {{4}, {5, 6}};

    public int method(int parameter[])[] {
        return parameter;
    }
}

// FILE: test.kt
import p.A

fun asAny(value: Any?): Any? = value

fun box(): String {
    val a = A()
    if ((asAny(a.field) as IntArray)[0] != 1) return "FAIL field"
    if (a.first[0] + a.second != 5) return "FAIL multiple declarators"
    if (a.mixed[1][1] != 6) return "FAIL mixed"
    if (a.method(intArrayOf(7))[0] != 7) return "FAIL method"
    return A.NAMES[0] + A.NAMES[1]
}

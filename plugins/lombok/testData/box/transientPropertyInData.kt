// IGNORE_BACKEND: JVM
// ISSUE: KT-91308

// FILE: JavaA.java
import lombok.Data;

@Data
public class JavaA {
    private final String id = "x";
    private transient int scratch = 7;
}

// FILE: test.kt
import lombok.Data

@Data
class A(val id: String, @Transient var scratch: Int = 7)

fun box(): String {
    val j1 = JavaA()
    val j2 = JavaA()
    j2.setScratch(9)
    if (j1 != j2) return "Fail: $j1 $j2"

    val a = A("x", 7)
    val b = A("x", 9)
    if (a != b) return "Fail: $a $b"
    return "OK"
}

// TARGET_BACKEND: JVM
// ISSUE: KT-93471
// FILE: p/A.java
package p;

public class A<T> {
    public class B<U> {
        public class C {
            public T outer;
            public U middle;
        }
    }

    public B<String>.C create(T outer, String middle) {
        B<String>.C result = new B<String>().new C();
        result.outer = outer;
        result.middle = middle;
        return result;
    }
}

// FILE: test.kt
import p.A

fun box(): String {
    val c = A<String>().create("O", "K")
    val outer: String = c.outer
    val middle: String = c.middle
    return outer + middle
}

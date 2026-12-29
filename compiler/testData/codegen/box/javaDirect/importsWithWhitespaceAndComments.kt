// TARGET_BACKEND: JVM
// ISSUE: KT-93472
// FILE: p/q/C.java
package p . /* comment */ q;

public class C {
    public static class Nested {
        public String o = "O";
    }

    public static final String K = "K";
}

// FILE: r/User.java
package r;

import java.util.
    ArrayList;
import p . /* comment */ q.*;
import static p . q . C . K;
import static p.q./* comment */C.*;

public class User {
    public static final String CONSTANT = K;

    public ArrayList<String> list = new ArrayList<>();
    public C outer = new C();
    public Nested nested = new Nested();
}

// FILE: test.kt
import r.User

const val K = User.CONSTANT

fun box(): String {
    val user = User()
    user.list.add(user.nested.o)
    val outer: p.q.C = user.outer
    return user.list[0] + K
}

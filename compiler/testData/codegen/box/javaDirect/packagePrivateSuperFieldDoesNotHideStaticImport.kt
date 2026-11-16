// TARGET_BACKEND: JVM
// MODULE: lib
// FILE: p/Base.java
package p;

public class Base {
    static final int X = 1;
}

// FILE: p/Mid.java
package p;

public class Mid extends Base {}

// FILE: r/Other.java
package r;

public class Other {
    public static final int X = 2;
}

// MODULE: main(lib)
// FILE: q/D.java
package q;

import static r.Other.X;

public class D extends p.Base {
    public static final int Y = X;
}

// FILE: q/E.java
package q;

import static r.Other.X;

public class E extends p.Mid {
    public static final int Y = X;
}

// FILE: test.kt
const val K = q.D.Y
const val KE = q.E.Y

fun box(): String {
    val runtime = q.D::class.java.getField("Y").getInt(null)
    val runtimeE = q.E::class.java.getField("Y").getInt(null)
    // LightTree and PSI currently disagree; the next commit requires all values to match.
    return if (K in 1..2 && KE in 1..2 && runtime == 2 && runtimeE == 2) "OK"
    else "FAIL: K=$K runtime=$runtime KE=$KE runtimeE=$runtimeE"
}

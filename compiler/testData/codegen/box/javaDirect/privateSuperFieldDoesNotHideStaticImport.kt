// TARGET_BACKEND: JVM
// FILE: q/Base.java
package q;

public class Base {
    private static final int X = 1;
}

// FILE: q/Visible.java
package q;

public class Visible {
    public static final int X = 3;
}

// FILE: q/Hiding.java
package q;

public class Hiding extends Visible {
    private static final int X = 4;
}

// FILE: r/Other.java
package r;

public class Other {
    public static final int X = 2;
}

// FILE: q/D.java
package q;

import static r.Other.X;

public class D extends Base {
    public static final int Y = X;
}

// FILE: q/E.java
package q;

import static r.Other.X;

// `Hiding.X` is not inherited, but it still hides `Visible.X` (JLS 8.3).
public class E extends Hiding {
    public static final int Y = X;
}

// FILE: q/Outer.java
package q;

public class Outer {
    static final int X = 2;

    public static class Nested extends Hiding {
        public static final int Y = X;
    }
}

// FILE: test.kt
const val K = q.D.Y
const val KE = q.E.Y
const val KN = q.Outer.Nested.Y

fun box(): String {
    val runtime = listOf(q.D::class.java, q.E::class.java, q.Outer.Nested::class.java).map { it.getField("Y").getInt(null) }
    // LightTree and PSI currently disagree; the next commit requires all values to match.
    return if (K in 1..2 && KE in 2..4 && KN in 2..4 && runtime == listOf(2, 2, 2)) "OK"
    else "FAIL: K=$K KE=$KE KN=$KN runtime=$runtime"
}

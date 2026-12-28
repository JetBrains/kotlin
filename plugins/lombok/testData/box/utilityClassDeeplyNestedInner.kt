// ISSUE: KT-93260
// FULL_JDK
// IGNORE_BACKEND_K2: JVM_IR
// Fails: C is treated as a static nested class of B, so `A.B().C()` is unresolved
// FILE: A.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A {
    public int util() { return 1; }

    public static class B {
        public int b = 1;

        public class C {
            public int c() { return b + 1; }
        }
    }

    public class B2 {
    }
}

// FILE: A1.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A1 {
    public class B {
        public class C {
            public String s() { return "A1"; }
        }
    }
}

// FILE: A10.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A10 {
    public static class B {
        public class C {
            public String s;
            public C() { s = "C()"; }
            public C(B b) { s = "C(B)"; }
        }
    }
}

// FILE: A14.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A14 {
    public static class B<T> {
        public T t;

        public class C {
            public T c() { return t; }
        }
    }
}

// FILE: main.kt

import java.lang.reflect.Modifier

class K1 : A.B() { val c = C() }
class K2 : A.B() { inner class E : A.B.C() }
class K4 : A10.B() { val s = C(A10.B()).s }

fun box(): String {
    if (Modifier.isStatic(A.B.C::class.java.modifiers)) return "Fail: C is static"
    if (!Modifier.isStatic(A.B2::class.java.modifiers)) return "Fail: B2 is not static"

    if (A.B().C().c() != 2) return "Fail: A.B().C()"
    if (A1.B().C().s() != "A1") return "Fail: A1.B().C()"
    if (K1().c.c() != 2) return "Fail: K1"
    if (K2().E().c() != 2) return "Fail: K2"
    if (K4().s != "C(B)") return "Fail: K4 ${K4().s}"
    if (A10.B().C().s != "C()") return "Fail: A10.B().C()"
    if (with(A.B()) { C() }.c() != 2) return "Fail: with"
    if ((A.B()::C)().c() != 2) return "Fail: bound reference"
    if ((A.B::C)(A.B()).c() != 2) return "Fail: unbound reference"

    val b = A14.B<String>()
    b.t = "OK"
    if (b.C().c() != "OK") return "Fail: A14"

    A.B2()
    return if (A.util() == 1) "OK" else "Fail: util"
}

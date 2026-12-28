// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93260
// FULL_JDK
// FILE: A.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A {
    public int util() { return 1; }

    public static class B {
        public class C {
            public int x = 2;
        }

        public C make() { return new C(); }
    }

    public class B2 {
    }
}

// FILE: A1.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A1 { public class B { public class C {} } }

// FILE: A2.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A2 { public static class B { public static class B1 { public class C {} } } }

// FILE: A3.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A3 { public static class B { public class C { public class D {} } } }

// FILE: A4.java

import lombok.experimental.UtilityClass;

public class A4 { @UtilityClass public static class U { public static class B { public class C {} } } }

// FILE: A5.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A5 { @UtilityClass public class U { public class B { public class C {} } } }

// FILE: A6.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A6 { public enum B { X; public class C {} } }

// FILE: A7.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A7 { public record B(int x) { public class C {} } }

// FILE: A8.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A8 { public interface I { class B { public class C {} } } }

// FILE: D.java

public class D extends A8.I.B {}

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

// FILE: A11.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A11 { public static class B { public class C { public C(int x) {} } } }

// FILE: A12.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A12 { public static class B { @lombok.AllArgsConstructor public class C { public int x; } } }

// FILE: A13.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A13 { public static class B { @lombok.Value public class C { int x; } } }

// FILE: A14.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A14 { public static class B<T> { public T t; public class C { public T c() { return t; } } } }

// FILE: A15.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A15 { public static class B { public class C<T> { public C(T t) {} } } }

// FILE: A16.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A16 { public static class B { public static class C {} } }

// FILE: A17.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A17 { public static class B { public class C { public static class S {} } } }

// FILE: Base.java

public class Base { public class C {} }

// FILE: A18.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class A18 { public static class B extends Base {} }

// FILE: N.java

import lombok.experimental.UtilityClass;

public class N {
    @UtilityClass
    public static class U { public int u() { return 1; } }

    public class M { public class C {} }
}

// FILE: main.kt

import lombok.experimental.UtilityClass

// Lombok makes static only the classes declared directly in a utility class, so C stays an inner class of B:
// `B().C()` must be resolved, and `B.C()` must be rejected

fun depth() {
    A.B().C()
    A.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A1.B().C()
    A1.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A2.B.B1().C()
    A2.B.B1.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A3.B().C().D()
    A3.B.C.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>D<!>()
    A4.U.B().C()
    A4.U.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A5.U.B().C()
    A5.U.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
}

fun containingClass() {
    A6.B.X.C()
    A6.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A7.B(1).C()
    A7.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A8.I.B().C()
    A8.I.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    D().C()
}

// C needs an instance of B
class K1 : A.B() { val c = C() }
class K2 : A.B() { inner class E : A.B.C() }

// A10.B.C(B) must not be taken for the outer instance of C()
fun constructors() {
    A10.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>(A10.B()).<!UNRESOLVED_REFERENCE!>s<!>
    A11.B().C(5)
    A11.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>(5)
    A12.B().C(5)
    A12.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>(5)
    A13.B().C(5)
    A13.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>(5)
}

fun generics() {
    A14.B<String>().C()
    A14.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A15.B().C("s")
    A15.B.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>("s")
}

// Type arguments of the outer class are required for an inner class
fun f(c: A14.B<String>.C) {}

fun useSites(b: A.B?) {
    with(A.B()) { C() }
    b?.C()
    object : <!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>A.B.C<!>() {}
}

val r1 = A.B()::C
val r2 = A.B::C

class K5 : <!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>A.B.C<!>()

fun boundaries() {
    // Must be rejected
    N.M.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>C<!>()
    A16.B().<!UNRESOLVED_REFERENCE!>C<!>()
    A.B.<!UNRESOLVED_REFERENCE!>make<!>()
    A.B.C.<!UNRESOLVED_REFERENCE!>x<!>

    // Must be resolved
    A.B2()
    A.util()
    N().M().C()
    A16.B.C()
    (A16.B::C)()
    A17.B.C.S()
    A18.B().C()
    A.B().make().x
    N.U.u()
}

class K6 : A.B2()

fun h(c: A.B.C) = c.x

// Lombok doesn't process Kotlin classes
<!ANNOTATION_IS_NOT_SUPPORTED!>@UtilityClass<!>
class Kt { class B { inner class C } }

val k = Kt.B().C()

/* GENERATED_FIR_TAGS: anonymousObjectExpression, classDeclaration, flexibleType, functionDeclaration, integerLiteral,
javaCallableReference, javaFunction, javaProperty, javaType, lambdaLiteral, nestedClass, nullableType,
propertyDeclaration, safeCall, stringLiteral */

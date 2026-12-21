// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92963

// FILE: p/JavaDefs.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

public class JavaDefs {
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    public static class ProtectedCtorTarget {
        public String stamp = "base-stamp";
    }

    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    public static class PrivateCtorTarget {
        public int v;
    }
}

// FILE: p/AccessLevels.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

public class AccessLevels {
    @NoArgsConstructor(access = AccessLevel.PROTECTED) public static class Prot {}
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class Priv {}
    @NoArgsConstructor(access = AccessLevel.PACKAGE) public static class Pkg {}
    @NoArgsConstructor(access = AccessLevel.MODULE) public static class Mod {}
    @NoArgsConstructor(access = AccessLevel.PUBLIC) public static class Pub {}
    @NoArgsConstructor(access = AccessLevel.NONE) public static class NoneLevel {}
}

// FILE: p/OtherAnnotations.java
package p;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.experimental.SuperBuilder;

public class OtherAnnotations {
    @RequiredArgsConstructor(access = AccessLevel.PROTECTED) public static class ReqProt {}
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE) public static class ReqPriv { public int x; }
    @AllArgsConstructor(access = AccessLevel.PRIVATE) public static class AllPriv {}
    // Lombok generates a package-private `Built()`
    @Builder public static class Built {}
    @Builder public static class Built2 {}
    @SuperBuilder public static class SuperB {}
}

// FILE: p/Combined.java
package p;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.Value;

public class Combined {
    @NoArgsConstructor(access = AccessLevel.PRIVATE) @AllArgsConstructor public static class NoPrivAll { public int x; }
    @NoArgsConstructor(access = AccessLevel.NONE) @AllArgsConstructor public static class NoneNoArgsAll { public int x; }
    @Data @NoArgsConstructor(access = AccessLevel.PRIVATE, force = true) public static class DataPriv { private final int x; }
    @Value @NoArgsConstructor(access = AccessLevel.PRIVATE, force = true) public static class ValuePriv { int x; }
}

// FILE: p/Shapes.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

public class Shapes {
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class Gen<T> {}
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class Ref {}
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class Aliased {}
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class InLambda {}
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class SamePkgPriv {}
    @NoArgsConstructor(access = AccessLevel.PROTECTED) public static class ProtSamePkg {}
}

// FILE: p/Outer.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

public class Outer {
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public class Inner {}
}

// FILE: p/Bases.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

public class Bases {
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class PrivBase {}
    @NoArgsConstructor(access = AccessLevel.PACKAGE) public static class PkgBase {}
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class PrivAnon {}
    @NoArgsConstructor(access = AccessLevel.PROTECTED) public static class ProtBase {}
    @NoArgsConstructor(access = AccessLevel.PROTECTED) public static class ProtSuper {}
    @NoArgsConstructor(access = AccessLevel.PROTECTED) public static class ProtAnon {}
}

// FILE: p/Boundaries.java
package p;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;

public class Boundaries {
    @NoArgsConstructor(access = AccessLevel.PRIVATE) public static class WithArg { public WithArg(int x) {} }
    @RequiredArgsConstructor(access = AccessLevel.PROTECTED) public static class ReqField { private final String s; }
    @AllArgsConstructor(access = AccessLevel.PRIVATE) public static class AllPrivField { private int x; }
    @NoArgsConstructor(access = AccessLevel.PRIVATE, staticName = "of") public static class StaticOf {}
    @Data(staticConstructor = "of") public static class DataOf {}
    @Builder public static class BuiltField { private int x; }
}

// FILE: p/samePackage.kt
package p

fun testSamePackage() {
    Shapes.<!INVISIBLE_REFERENCE!>SamePkgPriv<!>()
    Shapes.ProtSamePkg()
}

// FILE: test.kt
package other

import p.*

typealias TA = Shapes.Aliased

inline fun <reified T> mk(f: () -> T) = f()

fun testIssue() {
    val nonSubclass: JavaDefs.ProtectedCtorTarget = JavaDefs.<!INVISIBLE_REFERENCE!>ProtectedCtorTarget<!>()
    val external: JavaDefs.PrivateCtorTarget = JavaDefs.<!INVISIBLE_REFERENCE!>PrivateCtorTarget<!>()
}

fun testAccessLevels() {
    AccessLevels.<!INVISIBLE_REFERENCE!>Prot<!>()
    AccessLevels.<!INVISIBLE_REFERENCE!>Priv<!>()
    AccessLevels.<!INVISIBLE_REFERENCE!>Pkg<!>()
    AccessLevels.<!INVISIBLE_REFERENCE!>Mod<!>()
    AccessLevels.Pub()
    AccessLevels.NoneLevel()
}

fun testOtherAnnotations() {
    OtherAnnotations.<!INVISIBLE_REFERENCE!>ReqProt<!>()
    OtherAnnotations.<!INVISIBLE_REFERENCE!>ReqPriv<!>()
    OtherAnnotations.<!INVISIBLE_REFERENCE!>AllPriv<!>()
    OtherAnnotations.<!INVISIBLE_REFERENCE!>Built<!>()
    OtherAnnotations.Built2.builder().build()
    OtherAnnotations.<!INVISIBLE_REFERENCE!>SuperB<!>()
}

fun testCombined() {
    Combined.<!INVISIBLE_REFERENCE!>NoPrivAll<!>()
    Combined.NoPrivAll(1)
    Combined.<!INVISIBLE_REFERENCE!>NoneNoArgsAll<!>()
    Combined.NoneNoArgsAll(1)
    Combined.<!INVISIBLE_REFERENCE!>DataPriv<!>()
    Combined.<!INVISIBLE_REFERENCE!>ValuePriv<!>()
}

fun testShapes() {
    Shapes.<!INVISIBLE_REFERENCE!>Gen<!><String>()
    Outer().<!INVISIBLE_REFERENCE!>Inner<!>()
    val f: () -> Shapes.Ref = Shapes::<!INVISIBLE_REFERENCE!>Ref<!>
    <!INVISIBLE_REFERENCE!>TA<!>()
    mk { Shapes.<!INVISIBLE_REFERENCE!>InLambda<!>() }
}

class Sub : <!INVISIBLE_REFERENCE!>Bases.PrivBase<!>()
class Sub4 : <!INVISIBLE_REFERENCE!>Bases.PkgBase<!>()
class Sub2 : Bases.ProtBase() {
    fun make() = Bases.<!PROTECTED_CONSTRUCTOR_NOT_IN_SUPER_CALL!>ProtBase<!>()
}
class Sub3 : Bases.ProtSuper()

fun testAnonymous() {
    object : <!INVISIBLE_REFERENCE!>Bases.PrivAnon<!>() {}
    object : Bases.ProtAnon() {}
}

fun testBoundaries() {
    Boundaries.<!INVISIBLE_REFERENCE!>WithArg<!>()
    Boundaries.<!INVISIBLE_REFERENCE!>ReqField<!>("x")
    Boundaries.<!INVISIBLE_REFERENCE!>AllPrivField<!>(1)
    Boundaries.<!INVISIBLE_REFERENCE!>StaticOf<!>()
    Boundaries.StaticOf.<!INVISIBLE_REFERENCE!>of<!>()
    Boundaries.<!INVISIBLE_REFERENCE!>DataOf<!>()
    Boundaries.<!INVISIBLE_REFERENCE!>BuiltField<!>(1)
    Boundaries.<!INVISIBLE_REFERENCE!>ReqField<!>()
    Boundaries.<!INVISIBLE_REFERENCE!>AllPrivField<!>()
}

/* GENERATED_FIR_TAGS: anonymousObjectExpression, classDeclaration, flexibleType, functionDeclaration, functionalType,
integerLiteral, javaFunction, javaType, lambdaLiteral, localProperty, nullableType, propertyDeclaration, reified,
stringLiteral, typeAliasDeclaration, typeParameter */

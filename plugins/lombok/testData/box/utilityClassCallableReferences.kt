// ISSUE: KT-93266
// FULL_JDK
// WITH_STDLIB
// IGNORE_BACKEND_K2: JVM_IR
// Fails: FIR2IR crashes with IndexOutOfBoundsException on a callable reference to a member that becomes static
// FILE: A.java

import lombok.Builder;
import lombok.SneakyThrows;
import lombok.Synchronized;
import lombok.experimental.UtilityClass;

@UtilityClass
public class A {
    public int doStuff() { return 1; }
    public void unit() {}
    public int one(int x) { return x; }
    public int two(int x, String s) { return x + s.length(); }
    public int va(int... x) { return x.length; }
    public <T> T id(T t) { return t; }
    public int over(int x) { return x; }
    public int over(String s) { return 7; }
    public int getProp() { return 4; }
    int pkg() { return 5; }
    protected int prot() { return 6; }
    @SneakyThrows public int sneaky() { return 8; }
    @Synchronized public int sync() { return 9; }
    @Builder public String mk(int x) { return "" + x; }
}

// FILE: N.java

import lombok.NoArgsConstructor;
import lombok.experimental.UtilityClass;

@UtilityClass
public class N {
    public class B {}
    public class P { public int x; public P(int x) { this.x = x; } }
    public class G<T> { public T x; public G(T x) { this.x = x; } }
    @NoArgsConstructor public class L {}
}

// FILE: O.java

import lombok.experimental.UtilityClass;

public class O { @UtilityClass public class U { public int f() { return 1; } } }

// FILE: S.java

import lombok.experimental.UtilityClass;

public class S { @UtilityClass public static class U { public int f() { return 2; } } }

// FILE: W.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class W { @UtilityClass public class U { public int f() { return 3; } } }

// FILE: D.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class D { public class B { public class C {} } }

// FILE: F.java

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.UtilityClass;

@UtilityClass
public class F {
    public int f = 4;
    public final int c = 5;
    @Getter @Setter private int x = 6;
    public static int st() { return 1; }
    public static class SB {}
    public class IB { public int v = 3; public int g() { return 3; } }
    @AllArgsConstructor public class AB { public int v; }
    @Data public class DB { private final int v; }
    @Builder public String mk(int x) { return "" + x; }
}

// FILE: J.java

public class J { public int inst() { return 1; } public static int stat() { return 2; } }

// FILE: main.kt

import A.doStuff
import N.B
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

fun interface I { fun go(): Int }

inline fun inl(r: () -> Int) = r()

fun dflt(r: () -> Int = A::doStuff) = r()

typealias TA = A

class Sub(i: Int) : N.P(i)

val s10 by lazy(A::doStuff)

var f5 by F::f

suspend fun callSuspend(f: suspend () -> Int): Int = f()

fun runSuspend(block: suspend () -> Int): Int {
    var result = 0
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it.getOrThrow() })
    return result
}

fun box(): String {
    // Methods
    val a1 = A::doStuff
    if (a1() != 1) return "Fail a1"
    val a2 = A::unit
    if (a2() != Unit) return "Fail a2"
    val a3 = A::one
    if (a3(3) != 3) return "Fail a3"
    val a4 = A::two
    if (a4(1, "ab") != 3) return "Fail a4"
    val a5 = A::va
    if (a5(intArrayOf(1, 2)) != 2) return "Fail a5"
    val a6: () -> Int = A::va
    if (a6() != 0) return "Fail a6"
    val a7: (Int, Int) -> Int = A::va
    if (a7(1, 2) != 2) return "Fail a7"
    val a8: (String) -> String = A::id
    if (a8("id") != "id") return "Fail a8"
    val a9: (String) -> Int = A::over
    if (a9("s") != 7) return "Fail a9"
    val a10 = A::getProp
    if (a10() != 4) return "Fail a10"
    val a11 = A::pkg
    if (a11() != 5) return "Fail a11"
    val a12 = A::prot
    if (a12() != 6) return "Fail a12"
    val a13 = A::sneaky
    if (a13() != 8) return "Fail a13"
    val a14 = A::sync
    if (a14() != 9) return "Fail a14"
    val a15 = A::mk
    if (a15(10) != "10") return "Fail a15"

    // Constructors of nested classes that become static
    val n1 = N::B
    n1()
    val n2 = N::P
    if (n2(2).x != 2) return "Fail n2"
    val n3: (String) -> N.G<String> = N::G
    if (n3("g").x != "g") return "Fail n3"
    val n4 = N::L
    n4()
    val n5 = ::B
    n5()

    // Nested utility classes
    val u1 = O.U::f
    if (u1() != 1) return "Fail u1"
    val u2 = S.U::f
    if (u2() != 2) return "Fail u2"
    val u3 = W.U::f
    if (u3() != 3) return "Fail u3"

    // An inner class of a class nested in a utility class
    val d1 = D.B::C
    d1(D.B())

    // Use sites
    if ((A::doStuff)() != 1) return "Fail s1"
    if ((A::doStuff).name != "doStuff") return "Fail s2"
    val s3: () -> Unit = A::doStuff
    s3()
    val s4: suspend () -> Int = A::doStuff
    if (runSuspend { callSuspend(s4) } != 1) return "Fail s4"
    Runnable(A::doStuff).run()
    if (I(A::doStuff).go() != 1) return "Fail s6"
    if (java.util.stream.Stream.of(1, 2).map(A::one).toList() != listOf(1, 2)) return "Fail s7"
    if (listOf(1, 2).map(A::one) != listOf(1, 2)) return "Fail s8"
    if (inl(A::doStuff) != 1) return "Fail s9"
    if (s10 != 1) return "Fail s10"
    if (dflt() != 1) return "Fail dflt"
    if ((::doStuff)() != 1) return "Fail s11"
    if ((TA::doStuff)() != 1) return "Fail s12"

    // Must keep working
    if (A.doStuff() != 1) return "Fail f1"
    if ({ A.doStuff() }() != 1) return "Fail f2"
    val f3 = F::f
    f3.set(40)
    if (f3.get() != 40) return "Fail f3"
    if ((F::c)() != 5) return "Fail f4"
    f5 = 41
    if (F.f != 41) return "Fail f5"
    (F::setX)(60)
    if ((F::getX)() != 60) return "Fail f6"
    if ((F::builder)().x(8).build() != "8") return "Fail f8"
    if ((F::st)() != 1) return "Fail f9"
    (F::SB)()
    if ((F::AB)(11).v != 11) return "Fail f11"
    if ((F::DB)(12).v != 12) return "Fail f12"
    val f13: (F.IB) -> Int = F.IB::g
    if (f13(F.IB()) != 3) return "Fail f13"
    if ((F.IB()::g)() != 3) return "Fail f14"
    if ((F.IB::v)(F.IB()) != 3) return "Fail f15"
    if (Sub(13).x != 13) return "Fail sub"
    val f16: (J) -> Int = J::inst
    if (f16(J()) != 1) return "Fail f16"
    if ((J::stat)() != 2) return "Fail f17"

    return "OK"
}

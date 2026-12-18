// ISSUE: KT-92722
// TARGET_BACKEND: JVM
// WITH_STDLIB

// FILE: S2.java
import lombok.SuperBuilder;
@SuperBuilder
public sealed class S2 permits F2 { private String c; }

// FILE: F2.java
import lombok.SuperBuilder;
@SuperBuilder
public final class F2 extends S2 {}

// FILE: R8.java
import lombok.SuperBuilder;
@SuperBuilder
public sealed class R8 permits M8 { private String c; }

// FILE: M8.java
import lombok.SuperBuilder;
@SuperBuilder
public sealed class M8 extends R8 permits L8 {}

// FILE: L8.java
import lombok.SuperBuilder;
@SuperBuilder
public final class L8 extends M8 {}

// FILE: S9.java
import lombok.SuperBuilder;
@SuperBuilder
public sealed class S9 {
    private String c;
    @SuperBuilder public static final class Sub9 extends S9 {}
}

// FILE: Outer4.java
import lombok.SuperBuilder;
public class Outer4 {
    @SuperBuilder public sealed static class A4 permits B4 { private String c; }
    @SuperBuilder public non-sealed static class B4 extends A4 {}
}

// FILE: S5.java
import lombok.SuperBuilder;
@SuperBuilder
public sealed class S5<T> permits P5 { private T v; }

// FILE: P5.java
import lombok.SuperBuilder;
@SuperBuilder
public non-sealed class P5<T> extends S5<T> {}

// FILE: S1.java
import lombok.SuperBuilder;
@SuperBuilder public sealed class S1 permits P1 {
    private String c;
    public String getC() { return c; }
}

// FILE: P1.java
import lombok.SuperBuilder;
@SuperBuilder public non-sealed class P1 extends S1 {}

// FILE: S6.java
import lombok.SuperBuilder;
@SuperBuilder(builderMethodName = "make") public sealed class S6 permits P6 { private String c; }

// FILE: P6.java
import lombok.SuperBuilder;
@SuperBuilder(builderMethodName = "make") public non-sealed class P6 extends S6 {}

// FILE: SB30.java
import lombok.Builder;
@Builder public sealed class SB30 permits P30 { private String c; }

// FILE: P30.java
public final class P30 extends SB30 { P30() { super(null); } }

// FILE: SB31.java
import lombok.Builder;
public sealed class SB31 permits P31 { private final String c; @Builder SB31(String c) { this.c = c; } }

// FILE: P31.java
public final class P31 extends SB31 { P31() { super(null); } }

// FILE: SB34.java
import lombok.Builder;
@Builder(toBuilder = true) public sealed class SB34 permits P34 { private String c; }

// FILE: P34.java
public final class P34 extends SB34 { P34() { super(null); } }

// FILE: box.kt

import kotlin.test.*

fun box(): String {
    S2.builder()
    M8.builder()
    S9.builder()
    Outer4.A4.builder()
    S5.builder<String>().v("x").build()

    assertEquals("x", S1.builder().c("x").build().c)
    S6.make()

    SB30.builder().c("x").build()
    SB31.builder().c("x").build()
    val s: SB34 = P34()
    s.toBuilder().build()

    return "OK"
}

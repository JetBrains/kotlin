// ISSUE: KT-92963

// FILE: p/Pub.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PUBLIC)
public class Pub {
    public String s = "O";
}

// FILE: p/NoneLevel.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.NONE)
public class NoneLevel {
    public String s = "K";
}

// FILE: p/ProtSuper.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProtSuper {
    public String s = "O";
}

// FILE: p/ProtAnon.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProtAnon {
    public String s = "K";
}

// FILE: p/ProtSamePkg.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProtSamePkg {
    public String s = "O";
}

// FILE: p/PkgSamePkg.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PACKAGE)
public class PkgSamePkg {
    public String s = "K";
}

// FILE: p/NoPrivAll.java
package p;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
@AllArgsConstructor
public class NoPrivAll {
    public String s;
}

// FILE: p/Built2.java
package p;

import lombok.Builder;

@Builder
public class Built2 {
    public String s() { return "K"; }
}

// FILE: p/samePackage.kt
package p

fun samePackage(): String = ProtSamePkg().s + PkgSamePkg().s

// FILE: test.kt
import kotlin.test.*
import p.*

class Sub3 : ProtSuper()

fun box(): String {
    assertEquals("OK", Pub().s + NoneLevel().s)
    assertEquals("OK", Sub3().s + object : ProtAnon() {}.s)
    assertEquals("OK", samePackage())
    assertEquals("OK", NoPrivAll("O").s + Built2.builder().build().s())
    return "OK"
}

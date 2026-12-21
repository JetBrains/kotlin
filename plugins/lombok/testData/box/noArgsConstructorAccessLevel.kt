// ISSUE: KT-92963

// FILE: Pub.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PUBLIC)
public class Pub {
    public String s = "O";
}

// FILE: NoneLevel.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.NONE)
public class NoneLevel {
    public String s = "K";
}

// FILE: ProtSuper.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProtSuper {
    public String s = "O";
}

// FILE: ProtAnon.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProtAnon {
    public String s = "K";
}

// FILE: ProtSamePkg.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProtSamePkg {
    public String s = "O";
}

// FILE: PkgSamePkg.java
package p;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PACKAGE)
public class PkgSamePkg {
    public String s = "K";
}

// FILE: NoPrivAll.java
package p;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
@AllArgsConstructor
public class NoPrivAll {
    public String s;
}

// FILE: Built2.java
package p;

import lombok.Builder;

@Builder
public class Built2 {
    public String s() { return "K"; }
}

// FILE: samePackage.kt
package p

fun samePackage(): String = ProtSamePkg().s + PkgSamePkg().s

// FILE: test.kt
import p.*

class Sub3 : ProtSuper()

fun box(): String {
    if (Pub().s + NoneLevel().s != "OK") return "Fail 1"
    if (Sub3().s + object : ProtAnon() {}.s != "OK") return "Fail 2"
    if (samePackage() != "OK") return "Fail 3"
    if (NoPrivAll("O").s + Built2.builder().build().s() != "OK") return "Fail 4"
    return "OK"
}

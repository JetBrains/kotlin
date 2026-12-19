// TARGET_BACKEND: JVM
// IGNORE_BACKEND: JKLIB
// ^ KT-91301: JKlib can't mangle properties without accessors or backing field.
// SKIP_KT_DUMP

// FILE: Base.java
public class Base {
    public int f = 0;
}

// FILE: main.kt
open class Impl : Base()

inline fun testFakeOverrideField(i: Impl) {
    i.f
    i.f = 1
    i::f
}

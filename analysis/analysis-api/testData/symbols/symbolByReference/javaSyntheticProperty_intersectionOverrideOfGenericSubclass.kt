// ISSUE: KT-91797
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// Probe for #10157: the getter comes from the scope of an intersection type over 'Mid', whose own scope has a substitution override
// FILE: main.kt
fun <T : Any> some(mid: Mid<T>) {
    mid as Mid<Int>
    mid.f<caret>oo
}

// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
}

// FILE: Mid.java
public class Mid<U> extends Base<U> {
}

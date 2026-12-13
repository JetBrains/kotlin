// ISSUE: KT-91797
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The getter of the property comes from the scope of an intersection type, and the scope of 'Mid' has a substitution override instead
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

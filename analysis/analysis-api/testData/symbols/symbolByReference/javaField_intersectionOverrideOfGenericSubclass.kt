// ISSUE: KT-92046
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The field comes from the scope of an intersection type, and the scope of 'Mid' has a substitution override instead
// FILE: main.kt
fun <T : Any> some(mid: Mid<T>) {
    mid as Mid<Int>
    mid.va<caret>lue
}

// FILE: Base.java
public class Base<T> {
    public T value;
}

// FILE: Mid.java
public class Mid<U> extends Base<U> {
}

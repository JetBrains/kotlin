// ISSUE: KT-91797
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The getter of the property comes from the scope of an intersection type, which the scope of 'Base' doesn't have
// FILE: main.kt
fun <T : Any> some(base: Base<T>) {
    base as Base<Int>
    base.f<caret>oo
}

// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
}

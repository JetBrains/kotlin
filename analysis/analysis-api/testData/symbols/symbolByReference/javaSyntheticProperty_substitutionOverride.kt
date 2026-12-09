// ISSUE: KT-91797
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The accessors of the property are use-site substitution overrides, which the scope of 'Base' doesn't have
// FILE: main.kt
fun some(base: Base<String>) {
    base.f<caret>oo
}

// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
    public void setFoo(T value) {}
}

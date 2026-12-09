// ISSUE: KT-92424
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The accessors are substitution overrides in 'Derived', whose scope hides them behind the property
// FILE: main.kt
interface I {
    var foo: String
}

fun some(derived: Derived) {
    derived.f<caret>oo
}

// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
    public void setFoo(T value) {}
}

// FILE: Derived.java
public class Derived extends Base<String> implements I {
}

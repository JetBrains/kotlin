// ISSUE: KT-92424
// The accessors are substitution overrides in 'Derived' that keep their signatures, so their symbols are the accessors of 'Base'
// FILE: main.kt
interface I {
    var foo: String
}

fun some(derived: Derived) {
    derived.f<caret>oo
}

// FILE: Base.java
public class Base<T> {
    public String getFoo() { return ""; }
    public void setFoo(String value) {}
}

// FILE: Derived.java
public class Derived extends Base<String> implements I {
}

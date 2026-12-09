// ISSUE: KT-91799
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The setter is a substitution override in 'Derived', though its signature doesn't use 'T'
// FILE: main.kt
fun some(derived: Derived) {
    derived.f<caret>oo
}

// FILE: Parent.java
public class Parent {
    public String getFoo() { return ""; }
}

// FILE: Base.java
public class Base<T> extends Parent {
    public void setFoo(String value) {}
}

// FILE: Derived.java
public class Derived extends Base<String> {
}

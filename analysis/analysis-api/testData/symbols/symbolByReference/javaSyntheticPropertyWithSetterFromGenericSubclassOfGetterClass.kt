// ISSUE: KT-91799
// Probe for #10157: the setter is a substitution override in 'Derived' with an unchanged signature, the getter comes from 'Parent'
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

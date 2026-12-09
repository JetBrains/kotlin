// ISSUE: KT-91799
// FILE: main.kt
class Derived : Base() {
    override fun setFoo(value: String?) {}
}

fun some(derived: Derived) {
    derived.f<caret>oo
}

// FILE: Base.java
public class Base {
    public String getFoo() { return ""; }
    public void setFoo(String value) {}
}

// ISSUE: KT-91799
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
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

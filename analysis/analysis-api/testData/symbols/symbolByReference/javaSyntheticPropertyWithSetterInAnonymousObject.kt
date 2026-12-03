// ISSUE: KT-91799
// Probe for #10157: the setter of the property comes from an anonymous object
// FILE: main.kt
fun some() {
    val obj = object : Base() {
        override fun setFoo(value: String?) {}
    }
    obj.f<caret>oo
}

// FILE: Base.java
public class Base {
    public String getFoo() { return ""; }
    public void setFoo(String value) {}
}

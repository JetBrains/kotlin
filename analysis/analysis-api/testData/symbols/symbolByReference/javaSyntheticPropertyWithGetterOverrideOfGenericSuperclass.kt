// ISSUE: KT-91797
// FILE: main.kt
fun some(derived: Derived) {
    derived.f<caret>oo
}

// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
    public void setFoo(T value) {}
}

// FILE: Derived.java
public class Derived extends Base<String> {
    @Override
    public String getFoo() { return ""; }
}

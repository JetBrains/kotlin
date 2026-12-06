// ISSUE: KT-92046
// MODULE: base
// FILE: Base.java
public class Base<T> {
    public T value;
}

// MODULE: derived(base)
// FILE: Derived.java
public class Derived extends Base<String> {
    public String value;
}

// MODULE: main(derived, base)
// FILE: main.kt
fun test(derived: Derived) {
    derived.va<caret>lue
}

// MODULE: restoreInContextOf(derived, base)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

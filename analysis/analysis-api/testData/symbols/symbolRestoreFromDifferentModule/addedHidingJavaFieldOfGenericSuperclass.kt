// ISSUE: KT-92046
// 'value' is a substitution override in 'Derived' of 'before', and 'Derived' of 'after' hides it
// MODULE: base
// FILE: Base.java
public class Base<T> {
    public T value;
}

// MODULE: before(base)
// FILE: Derived.java
public class Derived extends Base<String> {
}

// MODULE: main(before, base)
// FILE: main.kt
fun test(derived: Derived) {
    derived.va<caret>lue
}

// MODULE: after(base)
// FILE: Derived.java
public class Derived extends Base<String> {
    public String value;
}

// MODULE: restoreInContextOf(after, base)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

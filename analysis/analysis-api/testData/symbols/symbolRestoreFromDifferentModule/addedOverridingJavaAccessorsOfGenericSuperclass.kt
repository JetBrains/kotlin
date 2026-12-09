// ISSUE: KT-92424
// JAVA_ACCESSOR_SYMBOL
// 'setFoo' is a substitution override in 'Derived' of 'before', and 'Derived' of 'after' overrides both accessors
// MODULE: i
// FILE: I.kt
interface I {
    var foo: String
}

// MODULE: base
// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
    public void setFoo(T value) {}
}

// MODULE: before(base, i)
// FILE: Derived.java
public class Derived extends Base<String> implements I {
}

// MODULE: main(before, base, i)
// FILE: main.kt
fun test(derived: Derived) {
    derived.f<caret>oo
}

// MODULE: after(base, i)
// FILE: Derived.java
public class Derived extends Base<String> implements I {
    @Override
    public String getFoo() { return ""; }

    @Override
    public void setFoo(String value) {}
}

// MODULE: restoreInContextOf(after, base, i)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

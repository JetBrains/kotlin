// ISSUE: KT-91797
// 'Derived' of 'before' declares neither accessor: 'getFoo' is a substitution override, and 'setFoo' comes from 'Parent'
// MODULE: base
// FILE: Parent.java
public class Parent {
    public void setFoo(String value) {}
}

// FILE: Base.java
public class Base<T> extends Parent {
    public T getFoo() { return null; }
}

// MODULE: before(base)
// FILE: Derived.java
public class Derived extends Base<String> {
}

// MODULE: main(before, base)
// FILE: main.kt
fun test(derived: Derived) {
    derived.f<caret>oo
}

// MODULE: after(base)
// FILE: Derived.java
public class Derived extends Base<String> {
    @Override
    public String getFoo() { return ""; }
}

// MODULE: restoreInContextOf(after, base)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

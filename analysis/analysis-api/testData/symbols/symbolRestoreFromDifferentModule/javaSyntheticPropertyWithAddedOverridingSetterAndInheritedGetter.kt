// ISSUE: KT-91799
// 'Derived' of 'before' declares neither accessor: 'setFoo' is a substitution override, and 'getFoo' comes from 'Parent'
// MODULE: base
// FILE: Parent.java
public class Parent {
    public String getFoo() { return ""; }
}

// FILE: Base.java
public class Base<T> extends Parent {
    public void setFoo(String value) {}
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
    public void setFoo(String value) {}
}

// MODULE: restoreInContextOf(after, base)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

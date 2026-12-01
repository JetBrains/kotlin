// ISSUE: KT-91797
// SYMBOL_BY_JAVA_PSI
// 'Derived' of 'after' has no 'setFoo', so the restore in its context shows the pointer after the method is deleted
// 'Derived' overrides 'getFoo' too, as in 'deletedOverridingJavaSetter.kt'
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
    @Override
    public String getFoo() { return ""; }

    @Override
    public void setFoo(String value) {}
}

// MODULE: main(before, base, i)
// FILE: main.kt
fun test(derived: Derived) {
    derived.f<caret>oo = ""
}

// MODULE: after(base, i)
// FILE: Derived.java
public class Derived extends Base<String> implements I {
    @Override
    public String getFoo() { return ""; }
}

// MODULE: restoreInContextOf(after, base, i)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

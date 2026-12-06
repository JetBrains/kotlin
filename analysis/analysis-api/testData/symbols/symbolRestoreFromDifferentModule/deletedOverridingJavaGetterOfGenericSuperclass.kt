// ISSUE: KT-91797
// SYMBOL_BY_JAVA_PSI
// 'Derived' of 'after' has no 'getFoo', so the restore in its context shows the pointer after the method is deleted
// MODULE: i
// FILE: I.kt
interface I {
    val foo: String
}

// MODULE: base
// FILE: Base.java
public class Base<T> {
    public T getFoo() { return null; }
}

// MODULE: before(base, i)
// FILE: Derived.java
public class Derived extends Base<String> implements I {
    @Override
    public String getFoo() { return ""; }
}

// MODULE: main(before, base, i)
// FILE: main.kt
fun test(derived: Derived) {
    derived.f<caret>oo
}

// MODULE: after(base, i)
// FILE: Derived.java
public class Derived extends Base<String> implements I {
}

// MODULE: restoreInContextOf(after, base, i)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

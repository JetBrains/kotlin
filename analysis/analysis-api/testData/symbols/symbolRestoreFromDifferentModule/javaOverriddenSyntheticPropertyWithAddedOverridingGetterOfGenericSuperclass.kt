// ISSUE: KT-91797
// The property of the member scope of 'Derived' takes inherited accessors before 'Derived' of 'after' overrides 'getFoo'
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
}

// MODULE: restoreInContextOf(after, base, i)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

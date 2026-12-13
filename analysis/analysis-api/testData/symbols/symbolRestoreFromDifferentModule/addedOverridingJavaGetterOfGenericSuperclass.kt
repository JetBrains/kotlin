// ISSUE: KT-92424
// JAVA_ACCESSOR_SYMBOL
// 'getFoo' is a substitution override in 'Derived' of 'before', and 'Derived' of 'after' overrides it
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

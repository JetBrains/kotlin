// ISSUE: KT-91797
// 'getFoo' is an intersection override in 'Both' of 'before', and 'Both' of 'after' overrides it
// MODULE: base
// FILE: First.java
public interface First {
    String getFoo();
}

// FILE: Second.java
public interface Second {
    String getFoo();
}

// MODULE: before(base)
// FILE: Both.java
public interface Both extends First, Second {
}

// MODULE: main(before, base)
// FILE: main.kt
fun test(both: Both) {
    both.f<caret>oo
}

// MODULE: after(base)
// FILE: Both.java
public interface Both extends First, Second {
    @Override
    String getFoo();
}

// MODULE: restoreInContextOf(after, base)
// FILE: restoreInContextOf.kt
fun restoreInContextOf() {
    <caret_restoreAt>
}

// ISSUE: KT-91797
// 'getFoo' is an intersection override in 'Both', which contains it as a fake override
// FILE: main.kt
fun some(both: Both) {
    both.f<caret>oo
}

// FILE: First.java
public interface First {
    String getFoo();
}

// FILE: Second.java
public interface Second {
    String getFoo();
}

// FILE: Both.java
public interface Both extends First, Second {
}

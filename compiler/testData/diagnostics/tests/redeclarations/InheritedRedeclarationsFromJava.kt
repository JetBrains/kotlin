// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92766

// FILE: JavaBase.java

// The overloads have different erasures, so they don't conflict in Java.
public class JavaBase {
    public <T extends Comparable<T>> void foo(T t) {}
    public <T extends Object & Comparable<T>> void foo(T t) {}
}

// FILE: JavaCollapsing.java

import java.util.List;

// The overloads only conflict in a derived class that substitutes T with List<R>.
public class JavaCollapsing<T, R> {
    public void foo(T t) {}
    public void foo(List<R> r) {}
}

// FILE: main.kt

class <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>DerivedFromJava<!> : JavaBase() {
    fun foo() {}
}

class <!CONFLICTING_OVERLOADS, CONFLICTING_OVERLOADS!>DerivedFromJavaCollapsing<!> : JavaCollapsing<List<String>, String>() {
    fun foo() {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, javaType */

// QUERY: annotations
// ISSUE: KT-92231
// FILE: JavaArray.java
public @interface JavaArray {
    String[] value();
}

// FILE: Test.kt
annotation class KtVararg(vararg val value: String)
annotation class Outer(val kotlin: KtVararg, val java: JavaArray)
annotation class OuterVararg(vararg val value: KtVararg)

@Outer(KtVararg(), JavaArray())
@OuterVararg(KtVararg(), KtVararg("foo"))
class <caret>Foo

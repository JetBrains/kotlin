// JVM_DEFAULT_MODE: enable
// JVM_TARGET: 1.8
// FILE: javaDefaultInterfaceMember.kt
interface KFoo2 : JIFoo

interface KFooUnrelated {
    fun foo()
}

interface KFoo3 : KFoo2, KFooUnrelated {
    override fun foo() {}
}

interface KBar2 : JIBar

inline value class TestFoo1(val x: Int) : JIFoo

inline value class TestFoo2(val x: Int) : KFoo2

inline value class TestFoo3(val x: Int) : KFoo3

inline value class TestBar1(val x: Int) : JIBar {
    override fun bar() {}
}

inline value class TestBar2(val x: Int) : KBar2 {
    override fun bar() {}
}

// FILE: JIFoo.java
public interface JIFoo {
    default void foo() {}
}

// FILE: JIBar.java
public interface JIBar {
    default void foo() {}
    default void bar() {}
}

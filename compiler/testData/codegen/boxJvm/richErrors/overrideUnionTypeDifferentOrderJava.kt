// LANGUAGE: +RichErrors
// ISSUE: KT-92211, KT-93056
// IGNORE_BACKEND: JVM

// FILE: J.java
public interface J<T> {
    String foo(T t);
}

// FILE: test.kt
error class Err
error class Err2

class C : J<Int | Err | Err2> {
    override fun foo(x: Int | Err2 | Err) = "OK"
}

fun box(): String {
    val impl: J<Int | Err | Err2> = C()
    return impl.foo(42)
}

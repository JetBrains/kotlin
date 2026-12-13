// FILE: main.kt
@Target(AnnotationTarget.TYPE)
annotation class A

interface I
interface J

class Box<T>(t: T)

fun test(x: @A I) {
    if (x is J) {
        <expr>Box(JavaClass.id(x))</expr>
    }
}

// FILE: JavaClass.java
public class JavaClass {
    public static <T> T id(T t) {
        return t;
    }
}

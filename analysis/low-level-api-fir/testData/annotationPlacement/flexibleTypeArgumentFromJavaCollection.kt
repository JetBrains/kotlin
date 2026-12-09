// FILE: main.kt
@Target(AnnotationTarget.TYPE)
annotation class A

class Box<T>(t: T)

fun test(x: @A String) {
    <expr>Box(JavaClass.list(x))</expr>
}

// FILE: JavaClass.java
import java.util.List;

public class JavaClass {
    public static <T> List<T> list(T t) {
        return null;
    }
}

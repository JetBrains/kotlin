// FILE: main.kt
fun usage(javaClass: JavaClass) {
    javaClass.foo()
}

// FILE: JavaClass.java
public class JavaClass {
    public void fo<caret>o() {}
}

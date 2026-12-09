// FILE: JavaBase.java
public class JavaBase {
    public JavaBase(int x) {}
}

// FILE: JavaInterface.java
public interface JavaInterface {
}

// FILE: JavaDerived.java
public class JavaDerived extends JavaBase implements JavaInterface {
    public JavaDerived() {
        super(0);
    }
}

// FILE: main.kt
fun test(value: Java<caret>Derived) {}

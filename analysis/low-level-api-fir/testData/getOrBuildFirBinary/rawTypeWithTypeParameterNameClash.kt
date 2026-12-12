// MAIN_FILE_NAME: KotlinClass
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// FILE: Box.java
public class Box<T> {}

// FILE: JavaClass.java
public class JavaClass {
    public static Box rawBox() {
        return null;
    }
}

// FILE: KotlinClass.kt
class KotlinClass<Box> {
    fun rawBox() = JavaClass.rawBox()
}

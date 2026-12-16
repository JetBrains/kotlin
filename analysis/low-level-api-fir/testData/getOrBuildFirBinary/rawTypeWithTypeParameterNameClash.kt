// MAIN_FILE_NAME: KotlinClass
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// The stub of a class from the root package has no qualifier, so stub-based FIR takes `Box` for the type parameter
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

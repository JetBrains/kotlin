// MAIN_FILE_NAME: KotlinClass
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// FILE: JavaClass.java
import java.util.List;
import java.util.Map;

public abstract class JavaClass {
    public abstract List rawList();

    public abstract List<List> rawListAsTypeArgument();

    public abstract Map.Entry rawMapEntry();
}

// FILE: KotlinClass.kt
abstract class KotlinClass {
    abstract val javaClass: JavaClass

    fun rawList() = javaClass.rawList()

    fun rawListAsTypeArgument() = javaClass.rawListAsTypeArgument()

    fun rawMapEntry() = javaClass.rawMapEntry()
}

// LIBRARY_PLATFORMS: JVM
// FILE: RawTypes.kt
abstract class RawTypes {
    abstract val javaClass: JavaClass

    fun rawList() = javaClass.rawList()

    fun rawListAsTypeArgument() = javaClass.rawListAsTypeArgument()

    fun rawMapEntry() = javaClass.rawMapEntry()
}

// FILE: JavaClass.java
import java.util.List;
import java.util.Map;

public abstract class JavaClass {
    public abstract List rawList();

    public abstract List<List> rawListAsTypeArgument();

    public abstract Map.Entry rawMapEntry();
}

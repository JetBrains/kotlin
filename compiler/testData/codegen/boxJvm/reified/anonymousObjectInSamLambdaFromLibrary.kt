// TARGET_BACKEND: JVM
// WITH_STDLIB
// FULL_JDK
// ISSUE: KT-92537

// MODULE: lib
// FILE: lib.kt
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.Optional

abstract class TypeRef<T> {
    val type: Type = (javaClass.genericSuperclass as ParameterizedType).actualTypeArguments[0]
}

inline fun <reified T> viaMap(): Type = Optional.of(1).map { object : TypeRef<T>() {}.type }.get()

// MODULE: main(lib)
// FILE: main.kt
fun box(): String {
    val type = viaMap<String>()
    return if (type == String::class.java) "OK" else "Fail: $type"
}

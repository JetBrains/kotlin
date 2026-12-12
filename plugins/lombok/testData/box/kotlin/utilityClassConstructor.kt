// ISSUE: KT-91123
// FULL_JDK
// FILE: UtilityClassConstructor.kt

import lombok.experimental.UtilityClass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier

@UtilityClass
class UtilityClassConstructor

fun box(): String {
    val constructor = UtilityClassConstructor::class.java.getDeclaredConstructor()
    if (!Modifier.isPrivate(constructor.modifiers)) return "Utility class constructor is not private"

    constructor.isAccessible = true
    return try {
        constructor.newInstance()
        "Utility class constructor did not throw"
    } catch (exception: InvocationTargetException) {
        val cause = exception.targetException
        if (cause is UnsupportedOperationException && cause.message == "This is a utility class and cannot be instantiated") {
            "OK"
        } else {
            "Unexpected exception: $cause"
        }
    }
}

// TARGET_BACKEND: JVM
// WITH_STDLIB
// FULL_JDK

// FILE: util.kt

package util

// Named local classes directly in inline functions are unsupported, so use an object method.
inline fun localClassInline(): Class<*> {
    val provider = object {
        fun get(): Class<*> {
            class Local
            return Local::class.java
        }
    }
    return provider.get()
}

private inline fun escapedPrivateLocalClassInline(): Class<*> {
    val provider = object {
        fun get(): Class<*> {
            class Local
            return Local::class.java
        }
    }
    return provider.get()
}

internal inline fun internalLocalClassInline(): Class<*> = escapedPrivateLocalClassInline()

// FILE: test.kt

package test

import util.*

private const val PUBLIC_ABI_FLAG = 1 shl 7

private fun metadataExtraInt(javaClass: Class<*>): Int =
    javaClass.getAnnotation(Metadata::class.java).extraInt

private fun isPublicAbi(javaClass: Class<*>): Boolean =
    metadataExtraInt(javaClass) and PUBLIC_ABI_FLAG != 0

private inline fun privateLocalClassInline(): Class<*> {
    val provider = object {
        fun get(): Class<*> {
            class Local
            return Local::class.java
        }
    }
    return provider.get()
}

fun box(): String {
    class Local
    val localClass = Local::class.java

    if (isPublicAbi(localClass)) {
        return "Fail: expected non-escaped local class to NOT be public ABI"
    }

    if (!isPublicAbi(localClassInline())) {
        return "Fail: expected local class from public inline function to be public ABI"
    }

    if (isPublicAbi(privateLocalClassInline())) {
        return "Fail: expected non-escaped (private inline function) local class to NOT be public ABI"
    }

    val escapedLocalClass = internalLocalClassInline()
    if (!java.lang.reflect.Modifier.isPublic(escapedLocalClass.modifiers)) {
        return "Fail: expected escaped private inline local class to have public JVM access"
    }
    if (!isPublicAbi(escapedLocalClass)) {
        return "Fail: expected escaped private inline local class to be public ABI, extraInt=${metadataExtraInt(escapedLocalClass)}"
    }

    return "OK"
}

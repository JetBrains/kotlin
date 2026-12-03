// LIBRARY_PLATFORMS: JVM
class AnyBoundsAmbiguousOverloads {
    // The overloads have the same erased bounds and parameters and differ only in the return type
    fun <T : Any> returnType(t: T): Int = 0

    fun <T> returnType(t: T): String = ""

    // Without the bound of `T`, which is absent from the JVM signature, the overloads differ only in the `Any` bound of `U`
    @JvmName("sameJvmName")
    fun <T : Any, U> anyBoundBeforeInterface(first: U) where U : Any, U : Comparable<U> {}

    @JvmName("sameJvmName")
    fun <T : Any, U : Comparable<U>> interfaceBoundOnly(second: U) {}
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: AnyBoundsAmbiguousOverloads.class[returnType]

// LIBRARY_PLATFORMS: JVM
class AnyBoundsWithJvmName {
    @JvmName("sameInterfaceBound")
    fun <T> anyBoundBeforeInterface(t: T) where T : Any, T : Comparable<T> {}

    @JvmName("sameInterfaceBound")
    fun <T : Comparable<T>> interfaceBoundOnly(t: T) {}

    fun <T : Comparable<T>> javaObjectBound(t: T) {}

    fun <T : java.lang.Object> javaObjectBound(t: T) {}

    @JvmName("sameNullableInterfaceBound")
    fun <T> nullableAnyBoundBeforeInterface(t: T) where T : Any?, T : Comparable<T> {}

    @JvmName("sameNullableInterfaceBound")
    fun <T : Comparable<T>> nullableInterfaceBoundOnly(t: T) {}
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: AnyBoundsWithJvmName.class[nullableInterfaceBoundOnly]

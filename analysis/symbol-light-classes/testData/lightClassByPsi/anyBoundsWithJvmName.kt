// LIBRARY_PLATFORMS: JVM
class AnyBoundsWithJvmName {
    @JvmName("sameInterfaceBound")
    fun <T> anyBoundBeforeInterface(t: T) where T : Any, T : Comparable<T> {}

    @JvmName("sameInterfaceBound")
    fun <T : Comparable<T>> interfaceBoundOnly(t: T) {}
}

// TARGET_BACKEND: JVM
// IGNORE_BACKEND: JVM
// WITH_STDLIB

private sealed interface Iface<P> {
    val parent: P
}

private data object Root : Iface<Nothing> {
    override val parent: Nothing
        get() = throw UnsupportedOperationException()
}

@JvmInline
private value class Wrapper<P : Iface<*>>(override val parent: P) : Iface<P>

private fun <P : Iface<*>> P.wrap(): Wrapper<P> = Wrapper(this)

private fun <P : Wrapper<*>> Wrapper<P>.unwrapOfDoubleWrapped(): P = Unit.let {
    this.parent
}

fun box(): String {
    val unwrapped = Root.wrap().wrap().unwrapOfDoubleWrapped()
    return if (unwrapped.parent == Root) "OK" else "Fail: $unwrapped"
}

typealias AnyAlias = Any

class AnyBounds {
    fun <T : Comparable<T>> anyBound(t: T) {}

    fun <T : Any> anyBound(t: T) {}

    fun <T : Comparable<T>> nullableAnyBound(t: T) {}

    fun <T : Any?> nullableAnyBound(t: T) {}

    fun <T : Comparable<T>> aliasToAnyBound(t: T) {}

    fun <T : AnyAlias> aliasToAnyBound(t: T) {}

    fun <T : CharSequence> anyBoundWithInterface(t: T) {}

    fun <T> anyBoundWithInterface(t: T) where T : Comparable<T>, T : Any {}
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: AnyBounds.class[aliasToAnyBound;anyBound;anyBoundWithInterface], AnyBoundsKt.class[AnyAlias]

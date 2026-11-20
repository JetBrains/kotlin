import kotlin.coroutines.Continuation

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

    fun <T : Any> anyBoundAndReturnType(t: T): Int = 0

    fun <T> anyBoundAndReturnType(t: T): String = ""

    fun <T : Any> anyBoundAndNullableReturnType(t: T): Int = 0

    fun <T> anyBoundAndNullableReturnType(t: T): Int? = null

    fun <T : Any> anyBoundAndArrayReturnType(t: T): Array<String> = emptyArray()

    fun <T> anyBoundAndArrayReturnType(t: T): Array<Any> = emptyArray()

    fun <T : Any> anyBoundAndUnitReturnType(t: T): Int = 0

    fun <T> anyBoundAndUnitReturnType(t: T) {}

    fun <T : Any> anyBoundAndPrimitiveArrayReturnType(t: T): IntArray = intArrayOf()

    fun <T> anyBoundAndPrimitiveArrayReturnType(t: T): Array<Int> = emptyArray()

    fun <T : Any> anyBoundAndInProjectedArrayReturnType(t: T): Array<String> = emptyArray()

    fun <T> anyBoundAndInProjectedArrayReturnType(t: T): Array<in String> = arrayOf<Any>()

    fun <T : Any> anyBoundAndSuspendFunction(t: T, continuation: Continuation<String>): String = ""

    suspend fun <T> anyBoundAndSuspendFunction(t: T): String = ""
}

interface ReturnTypeBox<T> {
    fun <V : Any> overrideWithPrimitiveReturnType(v: V): T
}

class OverrideWithPrimitiveReturnType : ReturnTypeBox<Int> {
    fun <V> overrideWithPrimitiveReturnType(v: V): String = ""

    override fun <V : Any> overrideWithPrimitiveReturnType(v: V): Int = 0
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: AnyBounds.class[aliasToAnyBound;anyBound;anyBoundAndArrayReturnType;anyBoundAndInProjectedArrayReturnType;anyBoundAndNullableReturnType;anyBoundAndPrimitiveArrayReturnType;anyBoundAndReturnType;anyBoundAndSuspendFunction;anyBoundAndUnitReturnType;anyBoundWithInterface], AnyBoundsKt.class[AnyAlias], OverrideWithPrimitiveReturnType.class[overrideWithPrimitiveReturnType], ReturnTypeBox.class[overrideWithPrimitiveReturnType]

// LIGHT_ELEMENTS_NO_DECLARATION: ReturnTypeBox.class[overrideWithPrimitiveReturnType]

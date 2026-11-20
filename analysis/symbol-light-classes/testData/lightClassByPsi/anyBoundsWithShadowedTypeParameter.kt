class Outer<U, T : U> {
    inner class Inner<U : T> {
        // The bound `U` of `T` is the type parameter of `Outer`, not the one of `Inner` that shadows it
        fun <V : Any> shadowedBoundAndReturnType(v: V): T? = null

        fun <V> shadowedBoundAndReturnType(v: V): Int = 0
    }
}

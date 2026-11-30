package y

// Y gets its first virtual method, which takes the vtable slot that x.X.own() has in the step-0 cache of x.kt.
open class Y {
    open fun added(): String = "y2"
}

fun yv(y: Y): String = y.added()

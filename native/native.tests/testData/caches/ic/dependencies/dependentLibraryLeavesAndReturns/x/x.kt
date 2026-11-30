package x

open class X : y.Y() {
    open fun own(): String = "x"
}

fun xv() = y.yv(X())

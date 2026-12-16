class A private constructor(val x: String, val y: String = x) {
    constructor() : this("")
    internal inline fun copy(s: String) = A(s)
}

fun box(): String = A().copy("OK").y

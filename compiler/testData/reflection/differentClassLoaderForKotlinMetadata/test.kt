object Obj

fun test(klass: Class<*>) {
    val obj = klass.kotlin.objectInstance
    if (obj == null) throw AssertionError("Kotlin metadata was not loaded")
    if (obj == Obj) throw AssertionError("Objects from different class loaders should not be equal")
}

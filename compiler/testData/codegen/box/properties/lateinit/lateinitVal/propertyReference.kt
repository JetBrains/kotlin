// LANGUAGE: +LateinitVals
// WITH_STDLIB

import kotlin.reflect.KMutableProperty1
import kotlin.reflect.KProperty1

class Holder {
    lateinit val value: String
}

fun box(): String {
    val reference: KProperty1<Holder, String> = Holder::value
    if (reference is KMutableProperty1<*, *>) return "FAIL: reference is mutable"
    val holder = Holder()
    holder.value = "OK"
    return reference.get(holder)
}

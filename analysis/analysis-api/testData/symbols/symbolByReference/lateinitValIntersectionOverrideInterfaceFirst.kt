// LANGUAGE: +LateinitVals
// ISSUE: KT-92128
interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

class InterfaceFirst : Named, Base()

fun usage(instance: InterfaceFirst) {
    instance.val<caret>ue
}

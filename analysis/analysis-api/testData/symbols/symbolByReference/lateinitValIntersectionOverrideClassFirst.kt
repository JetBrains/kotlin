// LANGUAGE: +LateinitVals
interface Named {
    val value: String
}

open class Base {
    open lateinit val value: String
}

class ClassFirst : Base(), Named

fun usage(instance: ClassFirst) {
    instance.val<caret>ue
}

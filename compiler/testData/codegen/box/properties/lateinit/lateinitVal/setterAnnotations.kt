// LANGUAGE: +LateinitVals
// TARGET_BACKEND: JVM
// WITH_STDLIB

@Retention(AnnotationRetention.RUNTIME)
annotation class Ann

class Holder {
    @set:Ann
    lateinit val onSetter: String

    @setparam:Ann
    lateinit val onParameter: String
}

fun box(): String {
    val onSetter = Holder::class.java.getDeclaredMethod("setOnSetter", String::class.java)
    if (onSetter.getAnnotation(Ann::class.java) == null) return "FAIL: no annotation on the setter"
    if (onSetter.parameterAnnotations[0].isNotEmpty()) return "FAIL: unexpected annotation on the parameter of the setter"

    val onParameter = Holder::class.java.getDeclaredMethod("setOnParameter", String::class.java)
    if (onParameter.getAnnotation(Ann::class.java) != null) return "FAIL: unexpected annotation on the setter"
    if (onParameter.parameterAnnotations[0].none { it is Ann }) return "FAIL: no annotation on the parameter of the setter"

    return "OK"
}

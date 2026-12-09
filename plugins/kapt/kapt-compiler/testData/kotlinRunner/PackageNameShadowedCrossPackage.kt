package test.generation

@Target(AnnotationTarget.CLASS)
annotation class Marker

@Marker
class WithNestedJava {
    class java

    val list: MutableList<String>? = null
    val map: Map<String, String>? = null
    val nestedSelfReference: java? = null

    fun returnsString(): String? = null
}

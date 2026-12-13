// EMIT_JVM_TYPE_ANNOTATIONS

package test.generation

@Target(AnnotationTarget.TYPE)
@Retention(AnnotationRetention.RUNTIME)
annotation class Anno

class test {
    val genericArgument: List<Names>? = null
    val annotatedGenericArgument: List<@Anno Names>? = null
    val annotatedNestedGenericArgument: List<@Anno Names.Nested>? = null

    fun genericParameter(parameter: Map<Names, Names.Nested>?) {}
}

class GenericSubclass<test> : GenericBase<Names>()

open class GenericBase<T>

class WithNestedKotlin {
    class kotlin

    suspend fun suspending(): String = ""
}

class Names {
    class Nested
}

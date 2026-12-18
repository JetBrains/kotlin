// COMPILER_ARGUMENTS: -Xjvm-expose-boxed
// The backend adds `@JvmExposeBoxed` to the bytecode of these functions, but not to their metadata
// FILE: Anno.kt
annotation class Anno

// FILE: ExposedResult.kt
class ExposedResult {
    fun consume(result: Result<String>?): String = ""

    @Anno
    fun consumeAnnotated(result: Result<String>?): String = ""
}

// TARGET_BACKEND: JVM
// LANGUAGE: +CompanionBlocks
// WITH_REFLECT

annotation class MarkInstance
annotation class MarkCompanion

interface I {
    @MarkInstance
    val x: Int

    companion {
        @MarkCompanion
        const val X = 42
    }
}

fun box(): String {
    if (I::x.annotations.singleOrNull() !is MarkInstance) return "Fail x: ${I::x.annotations}"
    if (I::X.annotations.singleOrNull() !is MarkCompanion) return "Fail X: ${I::X.annotations}"
    return "OK"
}

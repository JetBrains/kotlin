// LANGUAGE: +CompanionBlocks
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

// LANGUAGE: +CompanionBlocks

interface I {
    val instanceProperty: Int

    companion {
        const val constProperty = 42
        val property = "str"
        val propertyWithGetter: Int get() = 0
        val propertyWithFieldInGetter: Int = 0
            get() = field
    }
}

// LANGUAGE: +CompanionBlocks
// JVM_DEFAULT_MODE: NO_COMPATIBILITY
// WITH_STDLIB

@Target(AnnotationTarget.FIELD)
annotation class Field

@Target(AnnotationTarget.PROPERTY)
annotation class Property

annotation class Anno {
    companion object {
        @Field
        @Property
        @JvmStatic
        val property: Int = 42
    }
}

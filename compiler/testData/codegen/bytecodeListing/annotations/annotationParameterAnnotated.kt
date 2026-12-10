// JVM_DEFAULT_MODE: NO_COMPATIBILITY
// WITH_STDLIB

@Target(AnnotationTarget.PROPERTY)
annotation class Property

annotation class Anno(@Property val x: Int)

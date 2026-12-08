// LIBRARY_PLATFORMS: JVM

@java.lang.Deprecated
class DeprecatedClass @java.lang.Deprecated constructor(i: Int = 1) {
    @java.lang.Deprecated
    fun deprecatedFunction() {}

    @java.lang.Deprecated
    val propertyWithDeprecatedField: Int = 1

    @field:java.lang.Deprecated
    val propertyWithExplicitlyDeprecatedField: Int = 1

    @get:java.lang.Deprecated
    @set:java.lang.Deprecated
    var propertyWithDeprecatedAccessors: Int = 1
}

enum class EnumClass {
    @java.lang.Deprecated
    DeprecatedEntry
}

// LIGHT_ELEMENTS_NO_DECLARATION: EnumClass.class[getEntries;valueOf;values]

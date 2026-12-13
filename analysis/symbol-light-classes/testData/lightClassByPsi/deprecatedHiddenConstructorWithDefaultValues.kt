// LIBRARY_PLATFORMS: JVM

class Hidden @Deprecated("", level = DeprecationLevel.HIDDEN) constructor(i: Int = 1)

class HiddenWithJavaLangDeprecated @Deprecated("", level = DeprecationLevel.HIDDEN) @java.lang.Deprecated constructor(i: Int = 1)

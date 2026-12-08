// API_VERSION: 2.2

@SinceKotlin("2.3")
class FutureClass

@SinceKotlin("2.3")
object FutureObject

enum class EnumClass {
    @SinceKotlin("2.3")
    FutureEntry
}

// LIGHT_ELEMENTS_NO_DECLARATION: EnumClass.class[getEntries;valueOf;values]

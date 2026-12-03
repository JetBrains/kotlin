// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtEnumEntry
enum class E {
    @Deprecated("e", level = DeprecationLevel.ERROR)
    DeprecatedEntry,
    Regular
}

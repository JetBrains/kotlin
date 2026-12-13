// LANGUAGE: +CompanionBlocks
annotation class WithDeprecatedConst {
    companion {
        @Deprecated("", level = DeprecationLevel.ERROR)
        const val CONST: String = ""
    }
}

annotation class NameClash(val prop: Int) {
    companion {
        const val prop: Int = 42
    }
}

// LANGUAGE: +CompanionBlocks
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: AnnotationClassPropertyKt

annotation class Anno {
    companion {
        const val prop: Int = 42
    }
}

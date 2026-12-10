// LANGUAGE: +CompanionBlocks
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: AnnotationClassPropertyNameClashKt

annotation class Anno(val prop: Int) {
    companion {
        const val prop: Int = 42
    }
}

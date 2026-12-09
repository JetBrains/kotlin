// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// MAIN_FILE_NAME: SoleAnnotatedNullableAnyBoundKt

@Target(AnnotationTarget.TYPE)
annotation class TypeAnno

fun <T : @TypeAnno Any?> soleAnnotatedNullableAnyBound(x: T) {}

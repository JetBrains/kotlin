// EMIT_JVM_TYPE_ANNOTATIONS
// FULL_JDK
// SKIP_CLASSFILE_APT: testErrorLocationMapping: messages are not reported at Kotlin source lines yet
class Subject {



    val field:String = ""

    @MyAnnotation
    val annotationTrigger: String = ""

    fun annotatedMethod(value: List<@TypeAnnotation String>) {}
}

internal annotation class MyAnnotation

@Target(AnnotationTarget.TYPE)
annotation class TypeAnnotation

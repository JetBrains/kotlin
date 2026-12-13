// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE_FEATURE_TOGGLED: ProhibitJvmStaticInAnnotations

annotation class Anno {
    companion object {
        <!JVM_STATIC_IN_ANNOTATION_WARNING!>@JvmStatic<!>
        fun a() { }

        <!JVM_STATIC_IN_ANNOTATION_WARNING!>@JvmStatic<!>
        val b = Unit

        <!JVM_STATIC_IN_ANNOTATION_WARNING!>@JvmStatic<!>
        val c get() = Unit

        <!JVM_STATIC_IN_ANNOTATION_WARNING!>@get:JvmStatic<!>
        var d = Unit

        <!JVM_STATIC_IN_ANNOTATION_WARNING!>@set:JvmStatic<!>
        var e = Unit

        val f = Unit
            <!JVM_STATIC_IN_ANNOTATION_WARNING!>@JvmStatic<!> get

        var g get() = Unit; <!JVM_STATIC_IN_ANNOTATION_WARNING!>@JvmStatic<!> set(_) { }
    }
}

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetPropertyGetter,
annotationUseSiteTargetPropertySetter, functionDeclaration, getter, objectDeclaration, propertyDeclaration, setter */

// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE_FEATURE_TOGGLED: ProhibitJvmStaticInAnnotations

annotation class Anno {
    companion object {
        <!JVM_STATIC_IN_ANNOTATION_ERROR!>@JvmStatic<!>
        fun a() { }

        <!JVM_STATIC_IN_ANNOTATION_ERROR!>@JvmStatic<!>
        val b = Unit

        <!JVM_STATIC_IN_ANNOTATION_ERROR!>@JvmStatic<!>
        val c get() = Unit

        <!JVM_STATIC_IN_ANNOTATION_ERROR!>@get:JvmStatic<!>
        var d = Unit

        <!JVM_STATIC_IN_ANNOTATION_ERROR!>@set:JvmStatic<!>
        var e = Unit

        val f = Unit
            <!JVM_STATIC_IN_ANNOTATION_ERROR!>@JvmStatic<!> get

        var g get() = Unit; <!JVM_STATIC_IN_ANNOTATION_ERROR!>@JvmStatic<!> set(_) { }
    }
}

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetPropertyGetter,
annotationUseSiteTargetPropertySetter, functionDeclaration, getter, objectDeclaration, propertyDeclaration, setter */

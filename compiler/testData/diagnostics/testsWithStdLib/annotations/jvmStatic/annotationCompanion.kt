// RUN_PIPELINE_TILL: CODEGEN

annotation class Anno {
    companion object {
        @JvmStatic
        fun a() { }

        @JvmStatic
        val b = Unit

        @JvmStatic
        val c get() = Unit

        @get:JvmStatic
        var d = Unit

        @set:JvmStatic
        var e = Unit

        val f = Unit
            @JvmStatic get

        var g get() = Unit; @JvmStatic set(_) { }
    }
}

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetPropertyGetter,
annotationUseSiteTargetPropertySetter, functionDeclaration, getter, objectDeclaration, propertyDeclaration, setter */

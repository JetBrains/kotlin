// LANGUAGE: +LateinitVals
annotation class Anno

annotation class ParamAnno

class Foo {
    lateinit val plain: String

    @set:Anno
    @setparam:ParamAnno
    lateinit val withSetterAnnotations: String

    lateinit val withPrivateSetter: String
        private set

    lateinit val withAnnotatedSetter: String
        @Anno set
}

annotation class Anno

annotation class ParamAnno

lateinit val plain: String

@set:Anno
@setparam:ParamAnno
lateinit val withSetterAnnotations: String

@set:Anno
@setparam:ParamAnno
lateinit val withPrivateSetter: String
    private set

lateinit val withAnnotatedSetter: String
    @Anno set

class Foo {
    @set:Anno
    @setparam:ParamAnno
    lateinit val member: String
}

fun foo() {
    @set:Anno
    lateinit val local: String
}

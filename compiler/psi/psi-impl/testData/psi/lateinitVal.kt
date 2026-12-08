// LANGUAGE: +LateinitVals
annotation class Anno

annotation class ParamAnno

lateinit val plain: String

@set:Anno
@setparam:ParamAnno
lateinit val withSetterAnnotations: String

lateinit val withPrivateSetter: String
    private set

lateinit val withAnnotatedSetter: String
    @Anno set

private lateinit val privateProperty: String

lateinit val nullable: String?

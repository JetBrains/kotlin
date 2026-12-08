// LANGUAGE: +LateinitVals
annotation class Anno

lateinit val plain: String

lateinit val nullable: String?

lateinit val withPrivateSetter: String
    private set

lateinit val withAnnotatedSetter: String
    @Anno set

private lateinit val privateProperty: String

internal lateinit val internalProperty: String

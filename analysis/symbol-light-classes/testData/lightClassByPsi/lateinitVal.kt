// LANGUAGE: +LateinitVals
annotation class Anno

annotation class ParamAnno

open class Foo {
    lateinit val plain: String

    lateinit val nullable: String?

    lateinit val primitive: Int

    lateinit val list: List<String>

    @get:Anno
    @set:Anno
    @setparam:ParamAnno
    lateinit val annotated: String

    @Anno
    lateinit val withPropertyAnnotation: String

    @Deprecated("deprecated")
    lateinit val deprecated: String

    lateinit val withPrivateSetter: String
        private set

    lateinit val withProtectedSetter: String
        protected set

    lateinit val withInternalSetter: String
        internal set

    lateinit val withAnnotatedSetter: String
        @Anno set

    private lateinit val privateProperty: String

    protected lateinit val protectedProperty: String

    internal lateinit val internalProperty: String

    open lateinit val openProperty: String

    open lateinit val overriddenByLateinitVal: String
}

interface Named {
    val name: String
}

class Bar : Foo(), Named {
    override lateinit val name: String

    override var openProperty: String = ""

    override lateinit val overriddenByLateinitVal: String
}

class Generic<T> {
    lateinit val value: T
}

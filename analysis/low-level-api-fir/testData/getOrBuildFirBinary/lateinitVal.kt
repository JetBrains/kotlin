// LANGUAGE: +LateinitVals
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Foo
package one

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

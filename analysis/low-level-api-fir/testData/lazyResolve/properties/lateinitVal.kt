// LANGUAGE: +LateinitVals
annotation class Anno

annotation class ParamAnno

class Foo {
    @set:Anno
    @setparam:ParamAnno
    lateinit val na<caret>me: String
}

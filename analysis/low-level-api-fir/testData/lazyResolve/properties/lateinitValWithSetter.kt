// LANGUAGE: +LateinitVals
annotation class Anno

annotation class ParamAnno

class Foo {
    @setparam:ParamAnno
    lateinit val na<caret>me: String
        @Anno private set
}

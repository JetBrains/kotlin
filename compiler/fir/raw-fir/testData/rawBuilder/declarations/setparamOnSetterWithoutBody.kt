annotation class Anno

@setparam:Anno
var withDefaultSetter: String = ""

@setparam:Anno
var withPrivateSetter: String = ""
    private set

@setparam:Anno
var withAnnotatedSetter: String = ""
    @Anno set

@setparam:Anno
var withSetterBody: String = ""
    set(value) {}

class Foo {
    @setparam:Anno
    var member: String = ""
        protected set
}

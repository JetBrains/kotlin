// COMPILATION_ERRORS

class WithBody {}
@field Foo class AfterClassWithBody

class WithoutBody
@field Foo class AfterClassWithoutBody

val topLevelProperty = 1
@get Foo fun afterTopLevelProperty() {}

class Members {
    fun function() {}
    @param Foo class AfterFunction

    val memberProperty = 1
    @set Foo fun afterMemberProperty() {}
}

fun local() {
    @delegate Foo class Local
}

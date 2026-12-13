// TARGET_PLATFORM: JVM

external fun topLevelFunction()

class Regular {
    external fun function()

    fun nonExternalFunction() {}

    class Nested {
        external fun nestedFunction()
    }
}

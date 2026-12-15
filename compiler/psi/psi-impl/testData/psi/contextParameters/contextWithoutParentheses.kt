// COMPILATION_ERRORS
// ISSUE: KT-52767

context class C {
    fun foo() {}
}

context fun function() {}

context val property: Int = 1

class Members {
    context class Nested {
        fun foo() {}
    }

    context fun function() {}

    context val property: Int = 1
}

open class Base

interface Interface

// An `expect` class cannot call the supertype constructor, with or without a primary constructor.
expect class Expect : Base

expect class ExpectWithPrimary(x: Int) : Base, Interface

expect class ExpectWithSecondary : Base {
    constructor()
}

expect object ExpectObject : Base

expect class ExpectOuter {
    class Nested : Base

    companion object : Base
}

expect interface ExpectInterface : Interface

actual class Actual : Base()

actual class ActualWithPrimary actual constructor(x: Int) : Base(), Interface

actual class ActualWithSecondary : Base {
    actual constructor() : super()
}

actual object ActualObject : Base()

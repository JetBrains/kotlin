@Target(AnnotationTarget.CONSTRUCTOR)
annotation class Ctor

actual class Primary actual constructor()

actual class PrimaryWithProperty actual constructor(val x: Int)

actual class PrimaryWithVisibility internal actual constructor(x: Int)

actual class PrimaryWithAnnotation @Ctor actual constructor(x: Int)

// The class is `actual`, but its primary constructor is not.
actual class NonActualPrimary(x: Int)

actual class Secondary {
    actual constructor(s: String)

    internal actual constructor(i: Int)

    @Ctor
    actual constructor(l: Long)

    constructor(b: Boolean)
}

actual class PrimaryAndSecondary actual constructor(x: Int) {
    actual constructor() : this(0)
}

actual class Outer {
    actual class Nested actual constructor()

    actual inner class Inner {
        actual constructor(s: String)
    }
}

// The primary constructor of an `actual` annotation or value class is implicitly `actual`, so `actual` should not be rendered.
actual annotation class Annotation(val x: Int)

actual annotation class AnnotationWithExplicitActual actual constructor(val x: Int)

actual value class Value(val x: Int)

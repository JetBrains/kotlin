@Target(AnnotationTarget.CONSTRUCTOR)
annotation class Ctor

expect class Primary()

expect class PrimaryWithParameter(x: Int)

expect class PrimaryWithVisibility internal constructor(x: Int)

expect class PrimaryWithAnnotation @Ctor constructor(x: Int)

expect class Secondary {
    constructor(s: String)

    internal constructor(i: Int)

    fun member()
}

expect class NoConstructors

expect class Outer {
    class Nested(x: Int)
}

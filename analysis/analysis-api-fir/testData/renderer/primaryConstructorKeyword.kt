@Target(AnnotationTarget.CONSTRUCTOR)
annotation class Ctor

actual class Actual actual constructor()

class Private private constructor(x: Int)

class Annotated @Ctor constructor()

actual class Kept internal actual constructor()

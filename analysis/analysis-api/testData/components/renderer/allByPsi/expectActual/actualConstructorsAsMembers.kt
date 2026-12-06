// NO_PRIMARY_CONSTRUCTOR_IN_CLASS_HEADER
actual class Primary actual constructor()

actual class PrimaryWithProperty actual constructor(val x: Int)

actual class PrimaryWithVisibility internal actual constructor(x: Int)

actual class NonActualPrimary(x: Int)

actual class PrimaryAndSecondary actual constructor(x: Int) {
    actual constructor() : this(0)
}

expect class ExpectPrimary(x: Int)

expect class ExpectSecondary {
    constructor(s: String)
}

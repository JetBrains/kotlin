error object E1
error object E2

fun topLevelOrderChanged(x: Int | E1 | E2): String = "v1"
fun topLevelErrorOnlyOrderChanged(x: E1 | E2): String = "v1"
fun topLevelElementAdded(x: Int | E1): String = "v1"
fun topLevelElementRemoved(x: Int | E1 | E2): String = "v1"
fun topLevelElementChanged(x: Int | E1): String = "v1"
fun topLevelPrimaryChanged(x: Int | E1): String = "v1"
fun topLevelNonUnionToUnion(x: Int): String = "v1"
fun topLevelUnionToNonUnion(x: Int | E1): String = "v1"

open class Base {
    open fun orderChanged(x: Int | E1 | E2): String = "Base.v1"
    open fun elementAdded(x: Int | E1): String = "Base.v1"
    open fun elementChanged(x: Int | E1): String = "Base.v1"
}

open class MoveParent

open class MoveChild : MoveParent() {
    fun movedSameOrder(x: Int | E1 | E2): String = "Child.v1"
    fun movedOrderChanged(x: Int | E1 | E2): String = "Child.v1"
    fun movedElementAdded(x: Int | E1): String = "Child.v1"
    fun movedElementChanged(x: Int | E1): String = "Child.v1"
}

open class GenericMoveParent<T>

open class GenericMoveChild : GenericMoveParent<Int | E2>() {
    fun movedGeneric(x: Int | E1 | E2): String = "GenericChild.v1"
}

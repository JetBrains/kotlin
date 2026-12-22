fun callTopLevelOrderChanged() = topLevelOrderChanged(1)
fun callTopLevelErrorOnlyOrderChanged() = topLevelErrorOnlyOrderChanged(E1)
fun callTopLevelElementAdded() = topLevelElementAdded(1)
fun callTopLevelElementRemoved() = topLevelElementRemoved(1)
fun callTopLevelElementChanged() = topLevelElementChanged(1)
fun callTopLevelPrimaryChanged() = topLevelPrimaryChanged(1)
fun callTopLevelNonUnionToUnion() = topLevelNonUnionToUnion(1)
fun callTopLevelUnionToNonUnion() = topLevelUnionToNonUnion(1)

class FakeOverrideChild : Base()

fun callFakeOverrideOrderChanged() = FakeOverrideChild().orderChanged(1)
fun callFakeOverrideElementAdded() = FakeOverrideChild().elementAdded(1)
fun callFakeOverrideElementChanged() = FakeOverrideChild().elementChanged(1)

class RealOverrideChild : Base() {
    override fun orderChanged(x: Int | E1 | E2): String = "Child"
    override fun elementAdded(x: Int | E1): String = "Child"
    override fun elementChanged(x: Int | E1): String = "Child"
}

class ReorderedOverrideChild : Base() {
    override fun orderChanged(x: Int | E2 | E1): String = "ReorderedChild"
}

fun makeRealOverrideChild(): Base = RealOverrideChild()
fun makeReorderedOverrideChild(): Base = ReorderedOverrideChild()

fun callBaseOrderChangedOnOverride() = makeRealOverrideChild().orderChanged(1)
fun callBaseOrderChangedOnReorderedOverride() = makeReorderedOverrideChild().orderChanged(1)
fun callBaseElementAddedOnOverride() = makeRealOverrideChild().elementAdded(1)
fun callBaseElementChangedOnOverride() = makeRealOverrideChild().elementChanged(1)
fun callRealOverrideElementAdded() = RealOverrideChild().elementAdded(1)

fun callMovedSameOrder() = MoveChild().movedSameOrder(1)
fun callMovedOrderChanged() = MoveChild().movedOrderChanged(1)
fun callMovedElementAdded() = MoveChild().movedElementAdded(1)
fun callMovedElementChanged() = MoveChild().movedElementChanged(1)

fun callMovedGeneric() = GenericMoveChild().movedGeneric(1)

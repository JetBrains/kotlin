import abitestutils.abiTest

fun box() = abiTest {
    expectSuccess("v2") { callTopLevelOrderChanged() }
    expectSuccess("v2") { callTopLevelErrorOnlyOrderChanged() }
    expectFailure(linkage("Function 'topLevelElementAdded' can not be called: No function found for symbol '/topLevelElementAdded'")) {
        callTopLevelElementAdded()
    }
    expectFailure(linkage("Function 'topLevelElementRemoved' can not be called: No function found for symbol '/topLevelElementRemoved'")) {
        callTopLevelElementRemoved()
    }
    expectFailure(linkage("Function 'topLevelElementChanged' can not be called: No function found for symbol '/topLevelElementChanged'")) {
        callTopLevelElementChanged()
    }
    expectFailure(linkage("Function 'topLevelPrimaryChanged' can not be called: No function found for symbol '/topLevelPrimaryChanged'")) {
        callTopLevelPrimaryChanged()
    }
    expectFailure(linkage("Function 'topLevelNonUnionToUnion' can not be called: No function found for symbol '/topLevelNonUnionToUnion'")) {
        callTopLevelNonUnionToUnion()
    }
    expectFailure(linkage("Function 'topLevelUnionToNonUnion' can not be called: No function found for symbol '/topLevelUnionToNonUnion'")) {
        callTopLevelUnionToNonUnion()
    }

    expectSuccess("Base.v2") { callFakeOverrideOrderChanged() }
    expectFailure(linkage("Function 'elementAdded' can not be called: No function found for symbol '/FakeOverrideChild.elementAdded'")) {
        callFakeOverrideElementAdded()
    }
    expectFailure(linkage("Function 'elementChanged' can not be called: No function found for symbol '/FakeOverrideChild.elementChanged'")) {
        callFakeOverrideElementChanged()
    }

    expectSuccess("Child") { callBaseOrderChangedOnOverride() }
    expectSuccess("ReorderedChild") { callBaseOrderChangedOnReorderedOverride() }
    expectSuccess("Child") { makeRealOverrideChild().orderChanged(1) }
    expectSuccess("ReorderedChild") { makeReorderedOverrideChild().orderChanged(1) }

    expectFailure(linkage("Function 'elementAdded' can not be called: No function found for symbol '/Base.elementAdded'")) {
        callBaseElementAddedOnOverride()
    }
    expectFailure(linkage("Function 'elementChanged' can not be called: No function found for symbol '/Base.elementChanged'")) {
        callBaseElementChangedOnOverride()
    }
    expectSuccess("Child") { callRealOverrideElementAdded() }
    expectSuccess("Base.v2") { makeRealOverrideChild().elementAdded(1) }
    expectSuccess("Base.v2") { makeRealOverrideChild().elementChanged(1) }

    expectSuccess("Parent.v2") { callMovedSameOrder() }
    expectSuccess("Parent.v2") { callMovedOrderChanged() }
    expectFailure(linkage("Function 'movedElementAdded' can not be called: No function found for symbol '/MoveChild.movedElementAdded'")) {
        callMovedElementAdded()
    }
    expectFailure(linkage("Function 'movedElementChanged' can not be called: No function found for symbol '/MoveChild.movedElementChanged'")) {
        callMovedElementChanged()
    }

    expectSuccess("GenericParent.v2") { callMovedGeneric() }
}

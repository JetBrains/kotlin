import abitestutils.abiTest

fun box() = abiTest {
    val uninitializedRead = custom { it::class.simpleName == "UninitializedPropertyAccessException" }
    val secondAssignment = custom { it::class.simpleName == "InitializedPropertyAssignmentException" }
    val container = Container()

    // val -> lateinit val
    expectFailure(uninitializedRead) { readTopLevelValToLateinitVal() }
    expectFailure(uninitializedRead) { readValToLateinitVal(container) }

    // lateinit val -> val
    expectSuccess("v2") { readTopLevelLateinitValToVal() }
    expectFailure(linkage("Property accessor 'lateinitValToVal.<set-lateinitValToVal>' can not be called: No property accessor found for symbol '/lateinitValToVal.<set-lateinitValToVal>'")) { assignTopLevelLateinitValToVal("a") }
    expectSuccess("v2") { readLateinitValToVal(container) }
    expectFailure(linkage("Property accessor 'lateinitValToVal.<set-lateinitValToVal>' can not be called: No property accessor found for symbol '/Container.lateinitValToVal.<set-lateinitValToVal>'")) { assignLateinitValToVal(container, "a") }

    // lateinit val -> var
    expectSuccess("v2") { readTopLevelLateinitValToVar() }
    expectSuccess("b") { assignTopLevelLateinitValToVar("a"); assignTopLevelLateinitValToVar("b"); readTopLevelLateinitValToVar() }
    expectSuccess("v2") { readLateinitValToVar(container) }
    expectSuccess("b") { assignLateinitValToVar(container, "a"); assignLateinitValToVar(container, "b"); readLateinitValToVar(container) }

    // lateinit val -> lateinit var
    expectFailure(uninitializedRead) { readTopLevelLateinitValToLateinitVar() }
    expectSuccess("b") { assignTopLevelLateinitValToLateinitVar("a"); assignTopLevelLateinitValToLateinitVar("b"); readTopLevelLateinitValToLateinitVar() }
    expectFailure(uninitializedRead) { readLateinitValToLateinitVar(container) }
    expectSuccess("b") { assignLateinitValToLateinitVar(container, "a"); assignLateinitValToLateinitVar(container, "b"); readLateinitValToLateinitVar(container) }

    // lateinit var -> lateinit val
    expectFailure(uninitializedRead) { readTopLevelLateinitVarToLateinitVal() }
    expectSuccess("a") { assignTopLevelLateinitVarToLateinitVal("a"); readTopLevelLateinitVarToLateinitVal() }
    expectFailure(secondAssignment) { assignTopLevelLateinitVarToLateinitVal("b") }
    expectFailure(uninitializedRead) { readLateinitVarToLateinitVal(container) }
    expectSuccess("a") { assignLateinitVarToLateinitVal(container, "a"); readLateinitVarToLateinitVal(container) }
    expectFailure(secondAssignment) { assignLateinitVarToLateinitVal(container, "b") }

    // var -> lateinit val
    expectFailure(uninitializedRead) { readTopLevelVarToLateinitVal() }
    expectSuccess("a") { assignTopLevelVarToLateinitVal("a"); readTopLevelVarToLateinitVal() }
    expectFailure(secondAssignment) { assignTopLevelVarToLateinitVal("b") }
    expectFailure(uninitializedRead) { readVarToLateinitVal(container) }
    expectSuccess("a") { assignVarToLateinitVal(container, "a"); readVarToLateinitVal(container) }
    expectFailure(secondAssignment) { assignVarToLateinitVal(container, "b") }

    // open val -> open lateinit val
    val inheritsValToLateinitVal = InheritsOpenValToLateinitVal()
    expectFailure(uninitializedRead) { inheritsValToLateinitVal.read() }
    expectSuccess("a") { inheritsValToLateinitVal.assign("a"); inheritsValToLateinitVal.read() }
    expectFailure(secondAssignment) { inheritsValToLateinitVal.assign("b") }

    val overridesValToLateinitValWithVal = OverridesOpenValToLateinitValWithVal()
    expectSuccess("OverridesOpenValToLateinitValWithVal") { overridesValToLateinitValWithVal.read() }
    expectSuccess("OverridesOpenValToLateinitValWithVal") { overridesValToLateinitValWithVal.assign("a"); overridesValToLateinitValWithVal.read() }

    val overridesValToLateinitValWithVar = OverridesOpenValToLateinitValWithVar()
    expectSuccess("OverridesOpenValToLateinitValWithVar") { overridesValToLateinitValWithVar.read() }
    expectSuccess("b") { overridesValToLateinitValWithVar.assign("a"); overridesValToLateinitValWithVar.assign("b"); overridesValToLateinitValWithVar.read() }

    // open lateinit val -> open val
    val inheritsLateinitValToVal = InheritsOpenLateinitValToVal()
    expectSuccess("OpenLateinitValToVal.v2") { inheritsLateinitValToVal.read() }
    expectFailure(linkage("Property accessor 'value.<set-value>' can not be called: No property accessor found for symbol '/InheritsOpenLateinitValToVal.value.<set-value>'")) { assignInheritedOpenLateinitValToVal(inheritsLateinitValToVal, "a") }
    expectFailure(linkage("Property accessor 'value.<set-value>' can not be called: No property accessor found for symbol '/OpenLateinitValToVal.value.<set-value>'")) { assignThroughOpenLateinitValToVal(inheritsLateinitValToVal, "a") }

    val overridesLateinitValToValWithLateinitVal = OverridesOpenLateinitValToValWithLateinitVal()
    expectFailure(uninitializedRead) { overridesLateinitValToValWithLateinitVal.read() }
    expectFailure(linkage("Property accessor 'value.<set-value>' can not be called: No property accessor found for symbol '/OpenLateinitValToVal.value.<set-value>'")) { assignThroughOpenLateinitValToVal(overridesLateinitValToValWithLateinitVal, "a") }

    // open lateinit val -> open var
    val inheritsLateinitValToVar = InheritsOpenLateinitValToVar()
    expectSuccess("OpenLateinitValToVar.v2") { inheritsLateinitValToVar.read() }
    expectSuccess("b") { assignInheritedOpenLateinitValToVar(inheritsLateinitValToVar, "a"); assignThroughOpenLateinitValToVar(inheritsLateinitValToVar, "b"); inheritsLateinitValToVar.read() }

    val overridesLateinitValToVarWithLateinitVal = OverridesOpenLateinitValToVarWithLateinitVal()
    expectFailure(uninitializedRead) { overridesLateinitValToVarWithLateinitVal.read() }
    expectSuccess("a") { assignThroughOpenLateinitValToVar(overridesLateinitValToVarWithLateinitVal, "a"); overridesLateinitValToVarWithLateinitVal.read() }
    expectFailure(secondAssignment) { assignThroughOpenLateinitValToVar(overridesLateinitValToVarWithLateinitVal, "b") }
}

fun readTopLevelValToLateinitVal(): String = valToLateinitVal

fun readTopLevelLateinitValToVal(): String = lateinitValToVal
fun assignTopLevelLateinitValToVal(value: String) {
    lateinitValToVal = value
}

fun readTopLevelLateinitValToVar(): String = lateinitValToVar
fun assignTopLevelLateinitValToVar(value: String) {
    lateinitValToVar = value
}

fun readTopLevelLateinitValToLateinitVar(): String = lateinitValToLateinitVar
fun assignTopLevelLateinitValToLateinitVar(value: String) {
    lateinitValToLateinitVar = value
}

fun readTopLevelLateinitVarToLateinitVal(): String = lateinitVarToLateinitVal
fun assignTopLevelLateinitVarToLateinitVal(value: String) {
    lateinitVarToLateinitVal = value
}

fun readTopLevelVarToLateinitVal(): String = varToLateinitVal
fun assignTopLevelVarToLateinitVal(value: String) {
    varToLateinitVal = value
}

fun readValToLateinitVal(container: Container): String = container.valToLateinitVal

fun readLateinitValToVal(container: Container): String = container.lateinitValToVal
fun assignLateinitValToVal(container: Container, value: String) {
    container.lateinitValToVal = value
}

fun readLateinitValToVar(container: Container): String = container.lateinitValToVar
fun assignLateinitValToVar(container: Container, value: String) {
    container.lateinitValToVar = value
}

fun readLateinitValToLateinitVar(container: Container): String = container.lateinitValToLateinitVar
fun assignLateinitValToLateinitVar(container: Container, value: String) {
    container.lateinitValToLateinitVar = value
}

fun readLateinitVarToLateinitVal(container: Container): String = container.lateinitVarToLateinitVal
fun assignLateinitVarToLateinitVal(container: Container, value: String) {
    container.lateinitVarToLateinitVal = value
}

fun readVarToLateinitVal(container: Container): String = container.varToLateinitVal
fun assignVarToLateinitVal(container: Container, value: String) {
    container.varToLateinitVal = value
}

class InheritsOpenValToLateinitVal : OpenValToLateinitVal()

class OverridesOpenValToLateinitValWithVal : OpenValToLateinitVal() {
    override val value: String
        get() = "OverridesOpenValToLateinitValWithVal"
}

class OverridesOpenValToLateinitValWithVar : OpenValToLateinitVal() {
    override var value: String = "OverridesOpenValToLateinitValWithVar"
}

class InheritsOpenLateinitValToVal : OpenLateinitValToVal()

class OverridesOpenLateinitValToValWithLateinitVal : OpenLateinitValToVal() {
    override lateinit val value: String
}

class InheritsOpenLateinitValToVar : OpenLateinitValToVar()

class OverridesOpenLateinitValToVarWithLateinitVal : OpenLateinitValToVar() {
    override lateinit val value: String
}

fun assignThroughOpenLateinitValToVal(base: OpenLateinitValToVal, value: String) {
    base.value = value
}

fun assignThroughOpenLateinitValToVar(base: OpenLateinitValToVar, value: String) {
    base.value = value
}

fun assignInheritedOpenLateinitValToVal(derived: InheritsOpenLateinitValToVal, value: String) {
    derived.value = value
}

fun assignInheritedOpenLateinitValToVar(derived: InheritsOpenLateinitValToVar, value: String) {
    derived.value = value
}

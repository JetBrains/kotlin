val valToLateinitVal: String = "v1"
lateinit val lateinitValToVal: String
lateinit val lateinitValToVar: String
lateinit val lateinitValToLateinitVar: String
lateinit var lateinitVarToLateinitVal: String
var varToLateinitVal: String = "v1"

class Container {
    val valToLateinitVal: String = "v1"
    lateinit val lateinitValToVal: String
    lateinit val lateinitValToVar: String
    lateinit val lateinitValToLateinitVar: String
    lateinit var lateinitVarToLateinitVal: String
    var varToLateinitVal: String = "v1"
}

open class OpenValToLateinitVal {
    open val value: String
        get() = "OpenValToLateinitVal.v1"

    fun read(): String = value

    fun assign(newValue: String) {
    }
}

open class OpenLateinitValToVal {
    open lateinit val value: String

    fun read(): String = value
}

open class OpenLateinitValToVar {
    open lateinit val value: String

    fun read(): String = value
}

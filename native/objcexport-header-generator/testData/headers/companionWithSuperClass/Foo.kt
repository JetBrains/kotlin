open class ParentNoArg

open class ParentWithArg(val x: Int)

class WithNamedCompanion {
    companion object Key : ParentWithArg(42)
}

class WithUnnamedCompanion {
    companion object : ParentNoArg()
}

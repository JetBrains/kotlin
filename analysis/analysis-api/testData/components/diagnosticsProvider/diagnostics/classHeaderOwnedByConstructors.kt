open class Foo<T>(value: Int)

class BySecondaryConstructor : Foo<Unresolved> {
    constructor() : super(1)
}

open class Base

class ByPrimaryConstructor(b: Base) : Base<Int> by b

enum class WithConstructorInEntry {
    Entry() {
        constructor()
    }
}

// SUPPRESS_INDIVIDUAL_DIAGNOSTICS_CHECK: the constructors own the diagnostics reported on the supertypes

open class Base

open class BaseWithParameter(val x: Int)

open class GenericBase<T>

interface Interface

typealias BaseAlias = Base

class ImplicitPrimary : Base()

class ExplicitPrimary(x: Int) : BaseWithParameter(x), Interface

class PrivatePrimary private constructor() : Base()

class PrimaryAndSecondary(x: Int) : BaseWithParameter(x) {
    constructor() : this(0)
}

class GenericPrimary<T> : GenericBase<T>()

class AliasPrimary : BaseAlias()

// A class without a primary constructor cannot call the supertype constructor in its header.
class SecondaryOnly : Base {
    constructor() : super()

    constructor(x: Int) : super()
}

class SecondaryOnlyWithInterface : Interface, BaseWithParameter {
    constructor(x: Int) : super(x)
}

class GenericSecondaryOnly<T> : GenericBase<T> {
    constructor() : super()
}

class AliasSecondaryOnly : BaseAlias {
    constructor() : super()
}

class InterfaceSecondaryOnly : Interface {
    constructor()
}

class Outer {
    class Nested : Base()

    inner class Inner : Base {
        constructor() : super()
    }
}

// An object has no explicit constructors, so it always calls the supertype constructor in its header.
object Object : Base()

class WithCompanion {
    companion object : BaseWithParameter(0), Interface
}

enum class Enum : Interface {
    ENTRY
}

interface DerivedInterface : Interface

// An external class cannot call the supertype constructor either.
external open class ExternalBase

external class ExternalPrimary(x: Int) : ExternalBase

external class ExternalImplicitPrimary : ExternalBase, Interface

external object ExternalObject : ExternalBase

external class ExternalOuter {
    class Nested : ExternalBase
}

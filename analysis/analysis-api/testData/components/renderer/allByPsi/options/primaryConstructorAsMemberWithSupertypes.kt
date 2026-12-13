// NO_PRIMARY_CONSTRUCTOR_IN_CLASS_HEADER
open class Base

open class BaseWithParameter(val x: Int)

interface Interface

// The primary constructor is rendered as a class body member, so the supertype constructor cannot be called in the class header.
class ImplicitPrimary : Base()

class ExplicitPrimary(x: Int) : BaseWithParameter(x), Interface

class SecondaryOnly : Base {
    constructor() : super()
}

// The constructor of an object is never rendered, so the supertype constructor is still called in the header.
object Object : Base()

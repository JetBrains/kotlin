open class Base

class Implicit

// An empty primary constructor is the same as the implicit one, so it should not be rendered.
class Explicit()

class ExplicitWithSupertype() : Base()

// A class with secondary constructors has no implicit constructor, so the empty primary constructor cannot be left out.
class WithSecondary() {
    constructor(x: Int) : this()
}

class WithSecondaryAndSupertype() : Base() {
    constructor(x: Int) : this()
}

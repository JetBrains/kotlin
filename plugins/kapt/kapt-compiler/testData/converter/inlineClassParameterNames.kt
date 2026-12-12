// A parameter of an inline class type has an encoded name in the bytecode. The stub shows the source name,
// also for a method without a local variable table.

@JvmInline
value class IC(val s: String)

class C {
    @JvmName("bar")
    external fun bar(x: IC)
}

abstract class A {
    @JvmName("baz")
    abstract fun baz(y: IC)
}

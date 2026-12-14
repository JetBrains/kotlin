import kotlin.reflect.KClass

annotation class Anno(val value: KClass<*>)

@Anno(<expr>Unresolved::class</expr>)
class Foo

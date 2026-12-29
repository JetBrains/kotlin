import kotlin.reflect.KClass

class Box<T>

annotation class Anno(vararg val values: KClass<*>)

@Anno(Box::class, Map::class)
class F<caret>oo

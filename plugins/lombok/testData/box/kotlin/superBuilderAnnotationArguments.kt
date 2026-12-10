// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder(
    builderMethodName = "createBuilderBase",
    buildMethodName = "execute",
    toBuilder = true,
    setterPrefix = "setBase"
)
open class Base(val x: String)

@SuperBuilder(
    builderMethodName = "createBuilderImpl",
    buildMethodName = "execute",
    toBuilder = true,
    setterPrefix = "setImpl"
)
class Impl(x: String, val y: Int) : Base(x)

// Only some arguments changed, the others keep their defaults.
@SuperBuilder(setterPrefix = "with")
open class Prefixed(val value: Int)

@SuperBuilder
class NotPrefixed(value: Int, val other: Int) : Prefixed(value)

fun box(): String {
    val base = Base.createBuilderBase().setBaseX("base").execute()
    assertEquals("base", base.x)

    val impl = Impl.createBuilderImpl().setBaseX("impl").setImplY(1).execute()
    assertEquals("impl", impl.x)
    assertEquals(1, impl.y)

    val baseBuilder: Base.BaseBuilder<*, *> = base.toBuilder()
    val implBuilder: Impl.ImplBuilder<*, *> = impl.toBuilder()

    val base2 = baseBuilder.setBaseX("base2").execute()
    assertEquals("base2", base2.x)

    val impl2 = implBuilder.setBaseX("base3").setImplY(2).execute()
    assertEquals("base3", impl2.x)
    assertEquals(2, impl2.y)

    // Each setter keeps the prefix of the class that declares its property.
    val notPrefixed = NotPrefixed.builder().withValue(1).other(2).build()
    assertEquals(1, notPrefixed.value)
    assertEquals(2, notPrefixed.other)

    return "OK"
}

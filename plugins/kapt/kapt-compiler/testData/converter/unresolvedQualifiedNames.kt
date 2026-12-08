// CORRECT_ERROR_TYPES

@file:Suppress("UNRESOLVED_REFERENCE")
package test

import kotlin.reflect.KClass
import gen.Original as Aliased

annotation class Ref(vararg val value: KClass<*>)
annotation class En(val value: com.example.GenEnum)

class Known {
    companion object
}

// The package `com` exists, `gen` does not
@Ref(com.example.Missing::class, com.example.deep.Outer.Nested::class, gen.deep.Missing::class)
class Classes

@Ref(Known.Missing::class, test.Known.Missing::class, test.Missing::class, Aliased.Nested::class)
class NestedClasses

@En(com.example.GenEnum.A)
class EnumEntry

@com.example.Anno(com.example.Nested(com.example.Missing::class), e = com.example.GenEnum.A, known = Ref(String::class))
class UnresolvedAnnotation

// CORRECT_ERROR_TYPES

@file:Suppress("UNRESOLVED_REFERENCE")
package test

import kotlin.reflect.KClass
import gen.AliasedOriginal as Aliased
import gen.GenEnum as GE
import gen.GenAnno as GA

annotation class Ref(val value: KClass<*>)
annotation class Refs(val value: Array<KClass<*>>)
annotation class En(val e: gen.GenEnum)
annotation class Outer(val inner: Ref, val inners: Array<Ref> = [], val many: Refs = Refs([]))

class C {
    @Ref(Aliased::class)
    fun aliased() {}

    @Ref(Aliased.Nested::class)
    fun aliasedNested() {}

    @En(GE.A)
    fun aliasedEnum() {}

    @GA
    fun aliasedAnnotation() {}

    @Outer(Ref(gen.Missing::class), inners = [Ref(String::class), Ref(Aliased::class)], many = Refs([gen.Missing::class, Int::class]))
    fun nested() {}
}

@Ref(Aliased::class)
fun topLevel() {}

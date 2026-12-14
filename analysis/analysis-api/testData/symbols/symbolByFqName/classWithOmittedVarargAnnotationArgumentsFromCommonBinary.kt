// ISSUE: KT-92231
// class: lib/Foo
// TARGET_PLATFORM: Common

// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: Lib.kt
package lib

annotation class KtVararg(vararg val value: String)
annotation class KtVarargWithDefault(vararg val value: String = ["foo"])
annotation class Outer(val inner: KtVararg)

@KtVararg
@KtVarargWithDefault
@Outer(KtVararg())
class Foo

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}

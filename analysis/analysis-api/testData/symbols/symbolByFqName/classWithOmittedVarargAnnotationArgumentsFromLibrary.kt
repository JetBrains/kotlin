// ISSUE: KT-92231
// class: lib/Foo
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib/JavaArray.java
package lib;

public @interface JavaArray {
    String[] value();
}

// FILE: Lib.kt
package lib

annotation class KtVararg(vararg val value: String)
annotation class KtVarargWithDefault(vararg val value: String = ["foo"])
annotation class Outer(val inner: KtVararg)

@KtVararg
@KtVarargWithDefault
@Outer(KtVararg())
@JavaArray
class Foo

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}

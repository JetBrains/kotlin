// ISSUE: KT-92231
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: JavaArray.java
public @interface JavaArray {
    String[] value();
}

// FILE: JavaArrayWithDefault.java
public @interface JavaArrayWithDefault {
    String[] value() default {"foo"};
}

// FILE: Lib.kt
annotation class KtVararg(vararg val value: String)
annotation class KtVarargWithDefault(vararg val value: String = ["foo"])

// MODULE: main(lib)
// QUERY: annotations
// FILE: main.kt
@KtVararg
@KtVarargWithDefault
@JavaArray
@JavaArrayWithDefault
class <caret>Foo

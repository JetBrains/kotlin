// LANGUAGE: +LateinitVals
// TARGET_PLATFORM: JS
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package one

annotation class Anno

annotation class ParamAnno

class Foo {
    lateinit val plain: String

    @set:Anno
    @setparam:ParamAnno
    lateinit val withSetterAnnotations: String

    lateinit val withPrivateSetter: String
        private set

    lateinit val withAnnotatedSetter: String
        @Anno set
}

// MODULE: main(lib)
// FILE: main.kt

// class: one/Foo

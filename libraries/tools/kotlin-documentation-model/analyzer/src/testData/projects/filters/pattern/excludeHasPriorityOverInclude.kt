// MODULE: main
// INCLUDE: test.**
// INCLUDE_ANNOTATED_WITH: test.Public
// EXCLUDE: test.Container
// EXCLUDE_ANNOTATED_WITH: test.Hidden
// FILE: test/Container.kt
package test

annotation class Public
annotation class Hidden

class Container {
    @Public
    fun excluded() {}

    fun included() {}
}

@Public
@Hidden
class PublicAndHidden

@Public
class PublicOnly

// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * [Test] - link
 * [label][Foo] - labeled link
 * `[notALink]` - code span, not a link
 *
 * [Kotlin](https://kotlinlang.org) - url, not a link
 * [JetBrains][1] - reference url, not a link
 * <https://kotlinlang.org> - autolink, not a link
 *
 * [1]: https://www.jetbrains.com/
 */
class Test {
    /**
     * @param p [Test] - link in a tag
     * @return [Foo] - link in a tag
     */
    fun f(p: Int) = Unit
}

class Foo

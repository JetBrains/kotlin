// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * Description with a [Test] link, a [labeled link][Foo],
 * an [unresolved thing][NoSuchDeclaration], and a code span
 * `[notALink]` where the link must not be extracted.
 *
 * Markdown URL links are not declaration links:
 * [Kotlin](https://kotlinlang.org) and [JetBrains][1]
 * [1]: https://www.jetbrains.com/
 */
class Test {
    /**
     * Function with links in tags.
     *
     * @param p parameter with a [Test] link
     * @return the [Foo] value
     */
    fun f(p: Int) = Unit
}

class Foo

/** Bare URL <https://kotlinlang.org> is not a declaration link. */
fun markdownUrlLinks() {}

/** No links at all. */
fun plain() {}

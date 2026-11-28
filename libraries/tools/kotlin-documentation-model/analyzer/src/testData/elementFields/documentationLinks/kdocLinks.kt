// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * Description with a [Test] link, a [labeled link][Foo],
 * an [unresolved thing][NoSuchDeclaration], and a code span
 * `[notALink]` where the link must not be extracted.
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

/** No links at all. */
fun plain() {}

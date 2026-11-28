// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * Enum class documentation with a [Test] link and a `code span`.
 *
 * A second paragraph with HTML:
 * <iframe src="https://example.com" title="Example"></iframe>
 *
 * @property name the name of the entry
 */
enum class Test(val name: String) {
    /** FIRST entry */
    FIRST,

    /** SECOND entry with a [name] link */
    SECOND;

    /**
     * Tagged function with an indented code block:
     *
     *     val code = "block"
     *
     * @param p parameter of type [Int]
     * @return the [FIRST] entry
     * @throws IllegalStateException never thrown
     * @see Test
     */
    fun tagged(p: Int): Test = FIRST
}

/** Typealias with its own KDoc. */
typealias Alias = Test

/** Undocumented on purpose. */
fun plain() {}

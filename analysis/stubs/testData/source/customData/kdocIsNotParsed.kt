/**
 * A file-level comment with a [link] and `code`.
 */
package foo

import /** An import with a [link]. */ kotlin.String

/**
 * A class with a [Nested] link.
 *
 * @property value a property declared in the primary constructor
 * @constructor creates [Documented]
 */
class Documented(
    /** The value. */
    val value: Int,
) {
    /**
     * A function with a [kotlin.collections.List] link.
     *
     * @param x the parameter, see [value]
     * @return the result
     */
    fun function(x: Int): Int = x + value

    /** A property. */
    val property: String
        /** A getter. */
        get() = ""

    /** A nested class. */
    class Nested
}

/** A type alias. */
typealias Alias = Documented

/** An enum class. */
enum class Kind {
    /** An enum entry. */
    ENTRY,
}

fun withLocalClass() {
    /** A local class, so the body is parsed to stub it. */
    class Local
}

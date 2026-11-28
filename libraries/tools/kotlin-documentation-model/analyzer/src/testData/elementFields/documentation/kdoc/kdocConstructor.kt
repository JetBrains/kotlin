// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A class with a documented explicit primary constructor.
 *
 * @constructor Creates a user with the provided name.
 * @param name the user name
 * @see User
 * @property name the stored user name
 * @see String
 */
class User(val name: String) {
    /**
     * Secondary constructor documentation.
     *
     * @param count the number used to generate a name
     */
    constructor(count: Int) : this("user-$count")
}

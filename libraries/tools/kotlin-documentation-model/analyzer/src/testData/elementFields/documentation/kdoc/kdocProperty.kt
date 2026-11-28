// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A class whose primary-constructor properties are documented.
 *
 * @property name the person name
 * @property age the person age
 */
class Person(val name: String, var age: Int)

/**
 * A member property with its own KDoc.
 */
val Person.adult: Boolean get() = age >= 18

/**
 * An extension property.
 *
 * @receiver the string to measure
 */
val String.firstCharacter: Char get() = first()

// MODULE: main
// FILE: sample/Declarations.kt
package sample

/** @since release-one */
class Introduced /** @since release-two */ constructor() {
    constructor(first: String, @IntroducedAt("1") second: Int = 0) : this()
    @SinceKotlin("1.3")
    fun introducedFunction() {}
    fun introducedParameters(first: String, @IntroducedAt("1") second: Int = 0, @IntroducedAt("2") third: Boolean = false) {}
    /** @since release-three */
    val introducedProperty: String = ""
    fun plain() {}
}
/** @since release-four */
typealias IntroducedAlias = String
enum class IntroducedEnum {
    /** @since release-five */
    INTRODUCED,
    PLAIN,
}
fun plain() {}

// FILE: sample/IntroducedJava.java
package sample;
/** @since java-one */
public class IntroducedJava {
    /** @since java-two */
    public IntroducedJava() {}
    /** @since java-three */
    public void introducedMethod() {}
    public void plain() {}
}

// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * A sample used by the `@sample` tag.
 */
fun sampleFunction(): Int = 1

/**
 * A declaration with metadata tags.
 *
 * @author Example Author
 * @since 1.2
 * @sample sampleFunction
 */
fun documented() {}

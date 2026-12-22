// TODO KT-92988: external snippet text is empty
// MODULE: main
// SAMPLE_ROOTS: snippets
// FILE: example/Test.java
package example;

/**
 * Inline Kotlin snippet:
 * {@snippet lang="kotlin" :
 * fun greet(name: String) {
 *     println("Hello, $name!")
 * }
 * }
 *
 * External snippet from snippet-files:
 * {@snippet lang="kotlin" file="Extensions.kt"}
 *
 * External snippet from sample roots:
 * {@snippet lang="kotlin" file="KotlinSnippets.kt" region="dataClass"}
 */
public class Test {}

// FILE: example/snippet-files/Extensions.kt
// Extension function
fun String.capitalize(): String {
    return this.replaceFirstChar { it.uppercase() }
}

// FILE: snippets/KotlinSnippets.kt
// @start region="dataClass"
data class User(
    val name: String,
    val age: Int
)
// @end

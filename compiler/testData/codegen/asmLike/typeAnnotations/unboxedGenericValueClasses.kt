// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

package foo

@Target(AnnotationTarget.TYPE)
annotation class Anno

@JvmInline
value class Reordered<T>(val value: Map<Int, T>)

@JvmInline
value class Chained<T>(val value: Reordered<T>)

@JvmInline
value class Nested<T>(val value: List<List<T>>)

@JvmInline
value class Phantom<T>(val value: Int)

class Kotlin {
    // Expected backing-field signature: Ljava/util/Map<Ljava/lang/Integer;Ljava/lang/String;>;
    // Expected annotation path: 1;
    val reordered: Reordered<@Anno String> = TODO()

    // Both value-class layers are expanded.
    // Expected backing-field signature: Ljava/util/Map<Ljava/lang/Integer;Ljava/lang/String;>;
    // Expected annotation path: 1;
    val chained: Chained<@Anno String> = TODO()

    // Expected backing-field signature: Ljava/util/List<Ljava/util/List<Ljava/lang/String;>;>;
    // Expected annotation path: 0;0;
    val nested: Nested<@Anno String> = TODO()

    // Backing-field descriptor: I (int); no generic signature. This annotation should be omitted.
    val phantom: Phantom<@Anno String> = TODO()

    // Expected backing-field signature: Ljava/util/List<Lfoo/Reordered<Ljava/lang/String;>;>;
    // A value class used as a generic argument stays boxed: expected path 0;0;.
    val boxed: List<Reordered<@Anno String>> = TODO()

    // Expected backing-field signature: Lfoo/Phantom<Ljava/lang/String;>;
    // A nullable value class with primitive storage stays boxed. Preserve both annotations.
    val nullablePhantom: @Anno Phantom<@Anno String>? = TODO()

    // Expected annotation path: null
    val annotated: @Anno Reordered<String> = TODO()
}

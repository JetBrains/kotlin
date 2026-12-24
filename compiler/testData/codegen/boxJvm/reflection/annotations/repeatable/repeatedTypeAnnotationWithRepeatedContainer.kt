// TARGET_BACKEND: JVM
// EMIT_JVM_TYPE_ANNOTATIONS
// WITH_STDLIB
// FULL_JDK

// FILE: test.kt

@Target(AnnotationTarget.TYPE)
@JvmRepeatable(J.Box::class)
annotation class J(val id: Int) {
    @Target(AnnotationTarget.TYPE)
    @JvmRepeatable(Boxes::class)
    annotation class Box(val value: Array<J>)

    @Target(AnnotationTarget.TYPE)
    annotation class Boxes(val value: Array<Box>)
}

class KotlinCases {
    fun singleAndBox(): @J(1) @J.Box([J(2)]) String = ""
    fun repeated(): @J(1) @J(2) String = ""
    fun repeatedBoxes(): @J.Box([J(1)]) @J.Box([J(2)]) String = ""
    fun singleAndRepeatedBoxes(): @J(1) @J.Box([J(2)]) @J.Box([J(3)]) String = ""
    fun singleBetweenBoxes(): @J.Box([J(1)]) @J(2) @J.Box([J(3)]) String = ""
    fun repeatedBoxesAndSingle(): @J.Box([J(1)]) @J.Box([J(2)]) @J(3) String = ""
    fun repeatedAndBoxes(): @J(1) @J(2) @J.Boxes([J.Box([J(3)])]) String = ""
    fun boxesBetweenRepeated(): @J(1) @J.Boxes([J.Box([J(2)])]) @J(3) String = ""
    fun boxesAndRepeated(): @J.Boxes([J.Box([J(1)])]) @J(2) @J(3) String = ""
    fun allExplicit(): @J(1) @J.Box([J(2)]) @J.Boxes([J.Box([J(3)])]) String = ""

    // Java prohibits repeated annotations alongside their explicit container.
    fun oneExplicitBox(): @J(1) @J(2) @J.Box([J(3), J(4)]) String = ""
    fun twoExplicitBoxes(): @J(1) @J(2) @J.Box([J(3)]) @J.Box([J(4)]) String = ""
}

fun box(): String {
    for (method in JavaCases::class.java.declaredMethods) {
        val expected = method.annotatedReturnType
        val actual = KotlinCases::class.java.getDeclaredMethod(method.name).annotatedReturnType
        check(actual.annotations.contentEquals(expected.annotations)) {
            "${method.name}: expected ${expected.annotations.toList()}, got ${actual.annotations.toList()}"
        }
        for (annotation in listOf(J::class.java, J.Box::class.java)) {
            val javaAnnotations = expected.getAnnotationsByType(annotation)
            val kotlinAnnotations = actual.getAnnotationsByType(annotation)
            check(kotlinAnnotations.contentEquals(javaAnnotations)) {
                "${method.name}: expected ${javaAnnotations.toList()}, got ${kotlinAnnotations.toList()}"
            }
        }
    }

    // For combinations rejected by javac, only require that every value survives exactly once.
    for (name in listOf("oneExplicitBox", "twoExplicitBoxes")) {
        val type = KotlinCases::class.java.getDeclaredMethod(name).annotatedReturnType
        val boxes = type.getAnnotationsByType(J.Box::class.java)
        val ids = listOfNotNull(type.getAnnotation(J::class.java)?.id) + boxes.flatMap { box -> box.value.map { it.id } }
        check(ids.sorted() == listOf(1, 2, 3, 4)) { "$name returned $ids" }
    }
    return "OK"
}

// FILE: JavaCases.java

public interface JavaCases {
    @J(id = 1) @J.Box(@J(id = 2)) String singleAndBox();
    @J(id = 1) @J(id = 2) String repeated();
    @J.Box(@J(id = 1)) @J.Box(@J(id = 2)) String repeatedBoxes();
    @J(id = 1) @J.Box(@J(id = 2)) @J.Box(@J(id = 3)) String singleAndRepeatedBoxes();
    @J.Box(@J(id = 1)) @J(id = 2) @J.Box(@J(id = 3)) String singleBetweenBoxes();
    @J.Box(@J(id = 1)) @J.Box(@J(id = 2)) @J(id = 3) String repeatedBoxesAndSingle();
    @J(id = 1) @J(id = 2) @J.Boxes(@J.Box(@J(id = 3))) String repeatedAndBoxes();
    @J(id = 1) @J.Boxes(@J.Box(@J(id = 2))) @J(id = 3) String boxesBetweenRepeated();
    @J.Boxes(@J.Box(@J(id = 1))) @J(id = 2) @J(id = 3) String boxesAndRepeated();
    @J(id = 1) @J.Box(@J(id = 2)) @J.Boxes(@J.Box(@J(id = 3))) String allExplicit();
}

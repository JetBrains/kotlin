// TARGET_BACKEND: JVM
// WITH_REFLECT
// LANGUAGE: +CompanionBlocks

import kotlin.reflect.full.staticProperties
import kotlin.reflect.jvm.javaField
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Target(AnnotationTarget.PROPERTY)
annotation class PropertyMarker(val value: String)

@Target(AnnotationTarget.FIELD)
annotation class FieldMarker(val value: String)

annotation class Anno(@PropertyMarker("param") val param: Int) {
    companion {
        @PropertyMarker("property")
        const val PROPERTY_ANNOTATED = 1

        @FieldMarker("field")
        const val FIELD_ANNOTATED = 2

        @PropertyMarker("both")
        @FieldMarker("both")
        const val BOTH_ANNOTATED = 3

        const val PLAIN = 4
    }
}

fun propertyMarkers(annotations: List<Annotation>): List<String> = annotations.map { (it as PropertyMarker).value }

fun box(): String {
    // Skip this test for legacy implementation. Modern one reads annotations on annotation properties from metadata
    //  while the old one tries to read the synthetic $annotations method from annotation class itself rather than
    //  from generated DefaultImpls (KT-22463).
    val useK1 = Class.forName("kotlin.reflect.jvm.internal.SystemPropertiesKt").getMethod("getUseK1Implementation").invoke(null) == true
    if (useK1) return "OK"

    assertEquals(listOf("property"), propertyMarkers(Anno::PROPERTY_ANNOTATED.annotations))
    assertEquals(emptyList(), propertyMarkers(Anno::FIELD_ANNOTATED.annotations))
    assertEquals(listOf("both"), propertyMarkers(Anno::BOTH_ANNOTATED.annotations))
    assertEquals(emptyList(), propertyMarkers(Anno::PLAIN.annotations))
    assertEquals(listOf("param"), propertyMarkers(Anno::param.annotations))

    assertEquals("field", Anno::FIELD_ANNOTATED.javaField!!.getAnnotation(FieldMarker::class.java).value)
    assertEquals("both", Anno::BOTH_ANNOTATED.javaField!!.getAnnotation(FieldMarker::class.java).value)
    assertEquals(null, Anno::PROPERTY_ANNOTATED.javaField!!.getAnnotation(FieldMarker::class.java))

    val statics = Anno::class.staticProperties.associateBy { it.name }
    assertEquals(setOf("PROPERTY_ANNOTATED", "FIELD_ANNOTATED", "BOTH_ANNOTATED", "PLAIN"), statics.keys)
    assertEquals(listOf("property"), propertyMarkers(statics.getValue("PROPERTY_ANNOTATED").annotations))
    assertEquals(listOf("both"), propertyMarkers(statics.getValue("BOTH_ANNOTATED").annotations))
    assertEquals(1, statics.getValue("PROPERTY_ANNOTATED").getter.call())

    return "OK"
}

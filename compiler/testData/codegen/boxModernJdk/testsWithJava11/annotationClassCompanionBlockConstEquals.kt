// TARGET_BACKEND: JVM
// WITH_REFLECT
// LANGUAGE: +CompanionBlocks

import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.primaryConstructor

// earlier JDKs can throw even on synthetic static methods
// in annotation classes so this test checks that
// getCONST$annotations is generated in Anno$DefaultImpls
// and equals on annotation proxies still works as expected
@Target(AnnotationTarget.PROPERTY)
annotation class PropertyMarker

annotation class Anno {
    companion {
        @PropertyMarker
        const val CONST = 1
    }
}

@Anno
fun first() {}

@Anno
fun second() {}

fun box(): String {
    val first = ::first.findAnnotation<Anno>()!!
    val second = ::second.findAnnotation<Anno>()!!
    val reflectInstance = Anno::class.primaryConstructor!!.call()
    val instance = Anno()

    if (first != second) return "fail: proxy == proxy"
    if (first != reflectInstance) return "fail: proxy == kotlin-reflect instance"
    if (reflectInstance != first) return "fail: kotlin-reflect instance == proxy"
    if (first != instance) return "fail: proxy == instance"
    if (instance != first) return "fail: instance == proxy"
    return "OK"
}

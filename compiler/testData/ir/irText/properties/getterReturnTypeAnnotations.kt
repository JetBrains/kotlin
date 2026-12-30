// TARGET_BACKEND: JVM
// SKIP_KT_DUMP
// ISSUE: KT-67510

@Target(AnnotationTarget.TYPE)
annotation class TypeAnn(val name: String)

val explicitGetter: @TypeAnn("property") CharSequence
    get(): @TypeAnn("getter") CharSequence = ""

val implicitGetter: @TypeAnn("property") CharSequence
    get() = ""

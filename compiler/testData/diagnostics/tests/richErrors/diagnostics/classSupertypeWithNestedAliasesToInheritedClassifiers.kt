// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +NestedTypeAliases
error class E1

interface I<T>

open class Base {
    @Target(AnnotationTarget.TYPE)
    annotation class Tag

    class Nested
}

// The nested type aliases expand to classifiers inherited from `Base`
class PlainChild : Base(), I<PlainChild.NestedAlias> {
    typealias NestedAlias = Nested
}

class AnnotationChild : Base(), I<@AnnotationChild.Mark String> {
    typealias Mark = Tag
}

class UnionChild : Base(), I<UnionChild.NestedAlias | E1> {
    typealias NestedAlias = Nested
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, interfaceDeclaration, nestedClass, nullableType,
typeAliasDeclaration, typeParameter */

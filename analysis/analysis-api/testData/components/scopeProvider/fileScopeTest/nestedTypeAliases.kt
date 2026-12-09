// LANGUAGE: +NestedTypeAliases
class Outer {
    typealias NestedAlias = Outer

    class Nested {
        typealias DeeplyNestedAlias = Nested
    }
}

typealias TopLevelAlias = Outer.NestedAlias

// LANGUAGE: +NestedTypeAliases
// DO_NOT_REQUIRE_COMPLETE_POSSIBLE_NAMES: KT-92652
class Outer {
    typealias NestedAlias = Outer

    class Nested {
        typealias DeeplyNestedAlias = Nested
    }
}

typealias TopLevelAlias = Outer.NestedAlias

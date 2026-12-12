// LANGUAGE: +CompanionBlocks +CompanionExtensions
enum class E {
    A, B;

    class Nested
}

companion fun E.f() {
    <expr>entries</expr>
}

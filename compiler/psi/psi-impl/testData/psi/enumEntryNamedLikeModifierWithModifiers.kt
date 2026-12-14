// COMPILATION_ERRORS
// ISSUE: KT-90707
// ISSUE: KT-90777
enum class E1(x: String) {
    @Ann inline(""),
    public value {},
    private error("") {},
    ;
}

// `context(...)` followed by `,`, `;`, `}`, `(`, or `{` is parsed as an entry name with arguments
enum class E2(x: String) {
    context(""),
    ;
}

// `context(...)` followed by an entry name is still parsed as a context parameter list
enum class E3 {
    context(c: String) FIRST,
    ;
}

fun test(value: Any) {
    <caret>when (value) {
        is String -> {}
    }
}

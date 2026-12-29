fun test(text: CharSequence) {
    <caret>when (text) {
        is CharSequence -> {}
    }
}

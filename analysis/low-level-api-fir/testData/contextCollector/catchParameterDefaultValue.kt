fun test(text: Any) {
    try {
    } catch (e: Exception = if (text is String) Exception(<expr>text</expr>) else Exception()) {
    }
}

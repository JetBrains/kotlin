fun test(b: Boolean): Int {
    try {} catch (e: Exception = <expr>if (b) return 1 else Exception()</expr>) {}
    return 2
}

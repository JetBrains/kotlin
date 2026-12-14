// ISSUE: KT-90707
// ISSUE: KT-90777

enum class TransactionStatus(val code: String) {
    correct("correct"),
    error("error"),
    value("value") {},
    inline("inline"),
    context("context") {},
    ;
}

enum class WithContextEntry(val code: String) {
    context("context"),
}

fun box(): String {
    if (TransactionStatus.error.code != "error") return "FAIL 1: ${TransactionStatus.error.code}"
    if (TransactionStatus.value.code != "value") return "FAIL 2: ${TransactionStatus.value.code}"
    if (TransactionStatus.inline.name != "inline") return "FAIL 3: ${TransactionStatus.inline.name}"
    if (TransactionStatus.context.code != "context") return "FAIL 4: ${TransactionStatus.context.code}"
    if (TransactionStatus.values().size != 5) return "FAIL 5: ${TransactionStatus.values().size}"
    if (WithContextEntry.context.code != "context") return "FAIL 6: ${WithContextEntry.context.code}"
    return "OK"
}

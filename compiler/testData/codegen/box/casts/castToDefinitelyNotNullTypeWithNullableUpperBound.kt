fun <T : Any?> castWithNullableUpperBound(value: T): T & Any = value as (T & Any)

fun box(): String {
    if (castWithNullableUpperBound<String?>("OK") != "OK") return "FAIL: value"

    return try {
        castWithNullableUpperBound<String?>(null)
        "FAIL: expected NPE"
    } catch (_: NullPointerException) {
        "OK"
    }
}

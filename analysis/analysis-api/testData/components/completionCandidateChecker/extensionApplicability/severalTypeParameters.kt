fun <K, V> Map<K, V>.onMap() {}
fun <V> Map<String, V>.onMapWithStringKeys() {}
fun <V> Map<Int, V>.onMapWithIntKeys() {}
fun <K, V> MutableMap<K, V>.onMutableMap() {}

fun test(map: Map<String, Int>) {
    map.<caret>
}

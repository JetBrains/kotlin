fun <T> T.onAnything() {}
fun <T> List<T>.onList() {}
fun <K, V> Map<K, V>.onMap() {}
fun <T : CharSequence> T.onCharSequence() {}
fun <T : Comparable<T>> List<T>.onListOfComparable() {}

fun test(list: List<String>) {
    list.<caret>
}

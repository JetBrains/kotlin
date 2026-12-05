class P1 { private operator fun iterator(): Iterator<String> = listOf("p").iterator() }

fun s1() { for (x in P1()) println(x) }

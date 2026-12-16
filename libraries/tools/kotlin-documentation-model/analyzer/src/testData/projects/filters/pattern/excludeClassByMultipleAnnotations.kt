// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.SuppressMe1, test.SuppressMe2
// FILE: test/Multiple.kt
package test
annotation class SuppressMe1
annotation class SuppressMe2

@SuppressMe1
class Suppressed1

@SuppressMe2
class Suppressed2

class NotSuppressed

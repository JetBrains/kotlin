// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.SuppressMe
// FILE: test/Annotated.kt
package test
annotation class SuppressMe

@SuppressMe
class Annotated

class NotAnnotated

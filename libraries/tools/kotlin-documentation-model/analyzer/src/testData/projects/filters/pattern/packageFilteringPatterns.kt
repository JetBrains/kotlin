// MODULE: main
// INCLUDE: parent.some.**, parent.other.default.**
// EXCLUDE: parent.some.suppressed.**, parent.other.**
// FILE: parent/some/Some.kt
package parent.some

class Some

// FILE: parent/some/suppressed/Suppressed.kt
package parent.some.suppressed

class Suppressed

// FILE: parent/other/Other.kt
package parent.other

class Other

// FILE: parent/other/default/Default.kt
package parent.other.default

class Default

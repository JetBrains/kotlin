// MODULE: moduleA
// FILE: example/Testing.kt
package example

class Foo
class Bar

// MODULE: moduleB()()(moduleA)
// FILE: docs.md
// SKIP_FILE_NAME_VALIDATION
# Module moduleWithoutSources

Link to [example.Foo]

# Package example

Link to [example.Foo] and [Bar]

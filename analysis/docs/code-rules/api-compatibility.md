# Published API signatures stay compatible

Applies to: `**/src/**/*.kt`

For the public callables of the API surface that require no opt-in:

- No default parameter values: declare overloads. `@JvmOverloads` doesn't help, as the `$default` method still
  changes together with the signature.
- A parameter of an existing declaration is not renamed: callers may pass it by name.
- An `inline` function has a trivial body that delegates to a regular declaration. The body is copied into the
  client code, so a later change to it doesn't reach the clients that are already compiled.
- The value of an existing `const val` doesn't change, for the same reason. A constant that exists to be changed,
  such as a version in `KotlinStubVersions`, is not such a value.
- A top-level declaration stays in its file, and the file keeps its name, unless `@file:JvmName` preserves the name
  of the JVM facade class: the clients are compiled against that class.
- No experimental language features in signatures, unless the declaration is marked with an opt-in annotation.
  The `context(session: KaSession)` parameter of an endpoint is the only exception.

Reasons and examples: "Avoid Default Parameters in Stable APIs", "Review Parameter Names Carefully", "Mind the
Inlines", "Handle File-Level Declarations Properly" and "Avoid experimental language features" in
`analysis/docs/contribution-guide/api-development.md`.

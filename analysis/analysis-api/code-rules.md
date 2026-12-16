@/analysis/docs/code-rules/api-design.md

@/analysis/docs/code-rules/api-compatibility.md

@/analysis/docs/code-rules/api-naming.md

@/analysis/docs/code-rules/api-documentation.md

@/analysis/docs/code-rules/api-markers.md

# New endpoints are top-level context declarations

Applies to: `src`

A new public endpoint is a top-level function or property with `context(session: KaSession)`. It is not a member
of `KaSession` or of a session component interface (`components/`), and it gets no `@KaContextParameterApi` bridge.

The endpoint only delegates: to `KaInternals` through `internals`, to other endpoints or to members of the API
types. It doesn't check the lifetime itself: that is the job of the implementation behind `internals`. Only an
endpoint that passes the session to something that doesn't check it, such as a pointer, wraps its body in
`session.withValidityAssertion { … }`.

The endpoint goes into the domain package it belongs to (`types`, `symbols`, `scopes`, `expressions`, …) and into
the existing file of its capability (`types/typeRelations.kt` for a relation between types). A new package or file
is added only when no existing one fits. A new file is named after the capability and has no `@file:JvmName`.

Reasons and examples: "Endpoint Architecture" and "Handle File-Level Declarations Properly" in
`analysis/docs/contribution-guide/api-development.md`.

@/analysis/docs/code-rules/api-documentation.md

# Platform interface declarations require an opt-in

Applies to: `src`

Every public top-level declaration of the platform contract is annotated with `@KaPlatformInterface`, so that the
clients that depend on the platform interface by accident have to opt in. A nested class repeats the annotation:
the binary compatibility dump doesn't take it from the outer class.

A declaration that is public only for the implementation of the Analysis API is `@KaImplementationDetail` instead.

Reasons: "API Layer Markers" in `analysis/docs/contribution-guide/api-development.md`.

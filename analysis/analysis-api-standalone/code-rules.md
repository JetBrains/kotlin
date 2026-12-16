@/analysis/docs/code-rules/api-design.md

@/analysis/docs/code-rules/api-naming.md

@/analysis/docs/code-rules/api-documentation.md

# Implementation bridges require an opt-in

Applies to: `/src`

A declaration of the Standalone API that is public only for the implementation of the Analysis API (so that
`analysis-api-standalone-fir` can implement or reach it, as `KaInternalsProvider`) is `@KaImplementationDetail`.
A nested class repeats the annotation: the binary compatibility dump doesn't take it from the outer class.

Reasons: "Internal API Markers" in `analysis/docs/contribution-guide/api-development.md`.

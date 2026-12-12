@/analysis/docs/code-rules/api-design.md

@/analysis/docs/code-rules/api-compatibility.md

@/analysis/docs/code-rules/api-naming.md

@/analysis/docs/code-rules/api-documentation.md

@/analysis/docs/code-rules/api-markers.md

# PSI types have a common prefix

Applies to:
```
src/org/jetbrains/kotlin/psi
src/org/jetbrains/kotlin/kdoc
src/org/jetbrains/kotlin/resolution
```

A new public top-level class, interface or object of the Kotlin PSI has the `Kt` prefix (`KtElement`,
`KtExpression`), and one of the KDoc PSI has the `KDoc` prefix (`KDocTag`, `KDocSection`).

Reasons: "Use Common Prefixes for Top-Level Class-Like Declarations" in
`analysis/docs/contribution-guide/api-development.md`.

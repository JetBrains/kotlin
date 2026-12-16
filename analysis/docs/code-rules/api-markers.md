# API is guarded with opt-in markers

Applies to:
```
**/src/**/*.kt
**/src/**/*.java
```

The markers below are the ones of the Analysis API. The Kotlin PSI has its own with the `Kt` prefix
(`@KtExperimentalApi`, `@KtNonPublicApi`, `@KtIdeApi`, `@KtImplementationDetail`, `@KtPlatformInterface`, `@KtSpi`,
`@KtSpiExtensionPoint`), and they apply to its Java declarations too.

- A new public API starts as experimental: `@KaExperimentalApi`. It is still documented and covered with tests,
  and its KDoc says why it is experimental when there is a specific reason. A declaration that only moves
  (to another file or module) or restates an existing one with the same contract (a member that becomes a
  top-level endpoint) is not new: it keeps the stability of the original. A replacement with another contract is
  a new API. The exception is a declaration that fills a gap in a stable API (a missing overload or counterpart)
  or whose contract is certain to stay: it can be stable from the start.
- An API that exists for one audience is marked for it: `@KaIdeApi` for the Kotlin IntelliJ plugin,
  `@KaNonPublicApi` for JetBrains projects, `@KaPlatformInterface` for platforms and implementations of the
  Analysis API.
- A declaration that is public only for technical reasons is `@KaImplementationDetail`.
- A type that clients are expected to implement is `@KaSpi`, and its KDoc explains how to implement each member,
  not only how to use it. A member that is meant to be implemented and not called is `@KaSpiExtensionPoint`.
  When the type is registered as an extension point, its KDoc gives the extension point name and all its members
  are `@KaSpiExtensionPoint`. One type is never both an API for clients and an SPI.
- A class nested in a marked class repeats the marker: the binary compatibility dump doesn't take it from the
  outer class.
- A new opt-in annotation is added only when no existing one fits the audience and the guarantees. Its KDoc
  states the purpose, the audience and the compatibility guarantees.

Reasons and examples: "Guard API Endpoints with Annotations", "Use `@KaSpi` for Extendable Types" and
"Experimental API" in `analysis/docs/contribution-guide/api-development.md`; "Adding New APIs" in
`analysis/docs/contribution-guide/api-evolution.md`.

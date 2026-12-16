# API names follow the naming conventions

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the new and changed names of public callables of the API surface and of their parameters. An override keeps
the name it overrides (a Java PSI method such as `getCalleeExpression()`). Declarations that are public only for
technical reasons (`@KaImplementationDetail`, `@KtImplementationDetail`) and their members are not checked.

- No `get` prefix on functions, unless it carries a special meaning (such as an `operator` or a `getInstance`
  service accessor): `findClass(classId)`, `render()`, `evaluate()`.
- No `ka` and `kt` prefixes (`type`, not `kaType`; `declaration`, not `ktDeclaration`), unless a real clash has to
  be resolved.
- A boolean property has a prefix that says what is checked: `is…` for a state, `has…` for existence, `can…` for
  a capability, `should…` for a recommendation.
- Compound terms that are single words stay single words: `supertype`, `subtype`, `builtin`, `uint`
  (`superType`, `builtIn` and `uInt` are wrong).
- A reference to an entity of another domain (PSI ↔ Analysis API, symbols ↔ types) says which domain it leads to:
    - symbols: `symbol` (never `declaration`); `functionSymbol`, `propertySymbol`, `classSymbol`, `fileSymbol` when
      the kind has to be told apart;
    - types: `type`; `classType`, `functionType` only when the kind matters;
    - PSI: `psi` for a `PsiElement` or a `KtElement`, `declaration` for a `KtDeclaration`, `expression` for a
      `KtExpression` (`callExpression`, not `call`), `typeReference` (not `type`) for a `KtTypeReference`, `script`
      for a `KtScript`.

How to pick a good name beyond that (a short name that doesn't repeat the types around it, a verb for a function,
terms from the Kotlin documentation and not from the compiler) is described in "Naming Conventions" and "Expose
Semantic Concepts" in `analysis/docs/contribution-guide/api-development.md`. Follow it when naming a declaration.
A name that could be better by that advice is not reported; the bullets above apply all the same.

Reasons and examples: the same sections of the guide.

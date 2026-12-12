# Lifetime owners validate access

Applies to:
```
analysis-api/src
analysis-api-fir/src
```

- A type that holds symbols or types is a `KaLifetimeOwner`. Pure data (constant values, names, PSI) needs no
  lifetime.
- In the FIR implementation, a class bound to the session (a symbol, a session component) is a
  `KaFirSessionBoundOwner`, and every API member it implements wraps its body in `entryPointImplementation { … }`.
  The `PsiElement`s the member takes are passed to it (`entryPointImplementation(file) { … }`), which also checks
  that they can be analyzed in the session. A member that itself answers whether an element can be analyzed
  (`canBeAnalysed`) doesn't pass the element: the check would throw instead of answering.
- Other lifetime owners guard every API member with `withValidityAssertion { … }` or a direct
  `assertIsValidAndAccessible()` call. An API property that returns a value from the primary constructor is
  guarded too: the value is kept in a private property and exposed through a guarded getter.
- Only the members of the API are guarded. What an implementation class declares for its own use (`firSymbol`,
  an internal property with the owning symbol) needs no guard.
- `token`, `equals`, `hashCode` and `toString` are not validated: the validity check itself reads `token`, and the
  other three are called in uncontrolled contexts.
- A FIR implementation class that needs the session keeps the session itself, not a `KaSymbolByFirBuilder`
  (`firSymbolBuilder` is available wherever the session is in context). Helpers take the session as
  `context(analysisSession: KaFirSession)`, not as a session or a builder parameter. Where no session is in
  context (lazy initializers, visitor callbacks, pointer constructors), it is passed as an explicit context
  argument (`annotations(firSymbol, analysisSession = analysisSession)`).
- A pointer doesn't keep the session.

Reasons and examples: "Lifetime Management" and "Check Whether Your Entity Needs to be a `KaLifetimeOwner`" in
`analysis/docs/contribution-guide/api-development.md`.

# Exceptions carry details in attachments

Applies to:
```
**/src/**/*.kt
!*-generator
!testData
```

- A failed consistency check that needs context to be investigated is reported with `checkWithAttachment`,
  `requireWithAttachment` or `errorWithAttachment`. The context (PSI, FIR elements, designations) goes into the
  attachments (`withPsiEntry`, `withFirEntry`, `withFirDesignationEntry`, …).
- The exception message contains no code snippets and no names from the analyzed code (classes, functions,
  files). It is a constant text, possibly with data that says nothing about the user's code, such as the class of
  the element.

Reasons and examples: "Handle Errors Appropriately" in `analysis/docs/contribution-guide/api-development.md`.

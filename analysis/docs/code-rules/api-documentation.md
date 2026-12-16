# API documentation is exact

Applies to:
```
**/src/**/*.kt
**/src/**/*.java
!analysis-api-standalone-fir
```

For the KDoc of new and changed public declarations of the API surface (in Java files, the same in Javadoc, with
its own tags). Not checked: declarations that are public only for technical reasons (`@KaImplementationDetail`,
`@KtImplementationDetail`) and their members, overrides without a KDoc of their own, and a KDoc that the change
neither touches nor makes wrong. A declaration that the change deprecates explains the alternative in the
deprecation message and in the KDoc: the replacement, or the recommended approach when there is none.

- A result that can be `null` says when it is `null`, preferably in the sentence that describes the result
  ("…, or `null` if this type has not been expanded from an abbreviated type"). A declaration with the same
  contract as another one can link to it (`@see KaModuleProvider.module`) instead of repeating it.
- A precondition on the receiver or an argument whose violation ends in an `IllegalArgumentException` (thrown
  directly or by a helper such as `require`, in the declaration or in its implementation) is documented with
  `@throws` ("@throws IllegalArgumentException if the given class is not a sealed class"). Failed invariants and
  other internal checks (`check`, `error`, `checkWithAttachment`) are not documented, and neither are the checks
  that the session performs for all endpoints (lifetime, PSI that cannot be analyzed).
- The result is not described with a vague condition such as "if available", "if possible" or "when applicable":
  the KDoc gives the condition itself.
- A type that overrides `equals` and `hashCode` documents its equality contract, and the reason if the contract
  cannot conform to the one of `Object`.
- The KDoc doesn't contradict itself, the signature or what the declaration does.
- The text has no spelling or grammar mistakes.

What else a complete KDoc covers (when the declaration is needed, the order of a returned collection, edge cases,
the structure, examples) is described in "Documentation Standards", "Structure documentation comments" and "Test
Your Documentation's Completeness" in `analysis/docs/contribution-guide/api-development.md`. Follow it when writing
a KDoc. The lack of any of that is not reported; the bullets above apply all the same.

Reasons and examples: the sections above and "Document Equality Semantics" in the same guide.

# Properties and functions are documented differently

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the KDoc of new and changed public properties and functions of the API surface. A property is an attribute
and a function is an action, and the first sentence of the KDoc shows the difference. A KDoc that only links to
a declaration with the same contract (`@see KaModuleProvider.module`) has no description to check. Declarations
that are public only for technical reasons (`@KaImplementationDetail`, `@KtImplementationDetail`), their members
and a KDoc that the change doesn't touch are not checked either.

- The KDoc of a property is a noun phrase that names what the user gets (or sets): "The original type of the
  expression before the smart cast was applied.", "A [KaScope] containing the top-level declarations (such as
  classes, functions and properties) in the given [KaFileSymbol]." For a boolean property: "Whether the [KaType] is
  denotable." It doesn't start with a verb that describes a computation: no "Returns", "Gets", "Computes" or
  "Checks". A property of a function type is the exception: its KDoc says what the function does.
- The KDoc of a function starts with a verb in the third person that says what the action does: "Creates a new
  [KaType] based on the given type with the updated nullability specified by [isMarkedNullable].", "Renders the
  given [KaType] into a string." "Returns" fits a function whose action is to compute the result: "Returns whether
  this [KaType] is a subtype of [supertype]." A predicate function can also be described with "Whether".
- A function that only notifies its implementer (a listener method, a callback of an extension point) is not an
  action of the caller. Its KDoc says when it is called and what the implementation is expected to do: "This event
  is published after the caches have been invalidated." A function that is implemented to answer a query (a method
  of a provider) is not such a notification: its KDoc says what the implementation returns for the given input,
  in any sentence form ("Given a [KaModule], [getEnlargementScopes] returns…").
- The description of a function mentions its parameters in a natural sentence, as links (`[isMarkedNullable]`).
  The `@param` and `@return` tags are omitted when they would only repeat the description, the name or the type.
  They are for the special cases of a parameter or the result, and for details that would make the first sentence
  long. A missing tag is not reported.

Reasons and examples: "Document properties and functions differently" in
`analysis/docs/contribution-guide/api-development.md`.

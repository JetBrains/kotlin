# Public API types are designed for evolution

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the public types of the API surface:

- A new type that can be an interface is an interface (an annotation class, for example, cannot). A class is for
  sharing implementation or state (then an abstract class), or for the PSI infrastructure to instantiate (a PSI
  element class that element type and stub factories create).
- No `data class`: its generated members (`copy`, `componentN`) become a part of the API.
- No `Cloneable` and `clone()`: declare an explicit copy function and document what it copies.
- An existing sealed hierarchy or enum that requires no opt-in and has no escape hatch doesn't get a new entry:
  clients write exhaustive `when`s over it.
- Signatures don't expose compiler internals: FIR, IR and descriptor types, compiler enums and the like.
  The API declares its own abstraction instead. `Name`, `FqName`, `ClassId`, `CallableId` and PSI types are fine.
- Kotlin function types (`(KaType) -> Boolean`) are used instead of Java functional interfaces (`Predicate<KaType>`).

Whether a new sealed hierarchy or enum is the right shape, and whether it needs an escape hatch for new entries,
is weighed case by case ("Think Twice Before Introducing Sealed Classes or Enums" in the guide below) and is not
reported.

Reasons and examples: "API Guidelines" in `analysis/docs/contribution-guide/api-development.md`.

# API type hierarchies stay simple

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the public types of the API surface:

- No interface exists only to share a member (`KaSymbolWithModality`, `KaSymbolWithVisibility`): the member is
  declared in a type that clients pass around.
- An interface that clients pass around for a relation is named after it: `…Owner` for ownership, `…Container`
  for weaker containment (`KaDeclarationContainerSymbol`, the receiver of the member scopes).
- The inheritors of a sealed type with a single level of inheritance are nested in it and have simple names without
  the `Ka`/`Kt` prefix (`KaConstantValue.StringValue`). With two or more levels, or when the inheritors are passed
  around on their own, they are top-level and have full names.
- A nested name doesn't clash with a name that is imported by default or widely used
  (`KaAnnotationValue.ArrayValue`, not `Array`).

Reasons and examples: "Class and Interface Design" and "Naming Conventions" in
`analysis/docs/contribution-guide/api-development.md`.

# Properties are attributes, functions are actions

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the new and changed public callables of the API surface. An override keeps the kind of what it overrides
(a Java PSI method stays a function).

The cost of the computation doesn't decide: analysis is performed on demand, so the cost cannot be predicted, and
the user doesn't care whether the result is computed or taken from a cache.

- A property is a semantic attribute of the receiver, something the user gets or sets: `KaClassSymbol.isData`,
  `KtClassOrObject.symbol`, `KaFileSymbol.fileScope`.
- A function is an action: an endpoint that conceptually performs work (creates a type, resolves a call, renders
  a declaration) or has a side effect: `KaType.withNullability(…)`, `KtElement.resolveToCall()`, `KaType.render()`.
- An endpoint that takes parameters can only be a function (`KaClassSymbol.isSubClassOf(superClass)`). An attribute
  of one entity is not written as a top-level function taking the entity: it is an extension property of the
  entity (`KtFile.symbol`, not `symbol(file)`).

A parameterless endpoint that can be read both ways (a lazy query, a factory without arguments) is a design
decision and is not reported. The same goes for a convenience property or overload next to a function whose
parameter usually gets a trivial value (`KaScope.callables` next to `KaScope.callables(nameFilter)`).

Reasons and examples: "Choose Between Properties and Functions Based on Semantics" and "Provide Convenience
Properties for Simple Cases" in `analysis/docs/contribution-guide/api-development.md`.

# API members follow Kotlin conventions

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the new and changed public callables of the API surface. An override keeps the shape of what it overrides.

- An action on one entity is its member or extension function, not a top-level function taking the entity as
  a parameter.
  An operation on a group of entities is an extension of the collection type (`Iterable<KaType>.commonSupertype`).
- A shortcut on a base type to a member of its subtype (`KaType.symbol`) is a nullable extension, not an
  interface member with a default implementation.
- Endpoints for different kinds of the same entity share one name and differ in the receiver and the return type
  (`KtDeclaration.symbol`, `KtClass.symbol`, `KtProperty.symbol`).
- `operator` is used only for the conventional meaning of the operator (`contains`, `get`); `infix` is not used
  outside DSLs.

Reasons and examples: "Property and Function Design" in `analysis/docs/contribution-guide/api-development.md`.

# Absence and failure are a part of the API return type

Applies to:
```
**/src/**/*.kt
!analysis-api-standalone-fir
```

For the public callables of the API surface:

- Code under analysis may be incomplete or wrong. An endpoint whose result depends on resolution never assumes that
  a reference, a call or a type can be resolved: the unresolved case has a place in its result (`null`, an empty
  collection, a dedicated result type, a documented answer of a predicate).
- A lookup of one entity that finds nothing returns `null`, a search for several returns an empty collection.
  An exception is thrown only for a broken internal invariant, or for API misuse such as an invalid argument.
- The endpoints of one family and the overloads of one endpoint report absence in the same way (`findClass` and
  `findTypeAlias` both return `null`; not a `Result` for one of them).
- A collection return type is a decision: `List` for a small collection that is always computed, `Sequence` only
  when laziness makes the implementation notably cheaper.

Reasons and examples: "Avoid Unsafe Defaults", "Avoid Exceptions for Non-Exceptional Cases", "Ensure Consistent
Behavior Across Overloads" and "Choose Return Types Thoughtfully" in
`analysis/docs/contribution-guide/api-development.md`.

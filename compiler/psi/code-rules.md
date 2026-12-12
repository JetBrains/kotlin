# Converting Java PSI to Kotlin keeps the API

Applies to: `src`

A Java class that is converted to Kotlin keeps its binary and source API:

- A Java method becomes a Kotlin property only when the JVM signature stays the same. `@JvmName` is not available
  in interfaces, so a clash there cannot be fixed, and the method stays a function.
- A member that Kotlin callers see with a platform type (`PsiElement.getParent()` returns `PsiElement!`) doesn't
  become nullable or non-null: both break the callers. The implementation delegates to a Java method, and the
  return type stays implicit.

Reasons: "Java-Kotlin Interoperability (PSI)" in `analysis/docs/contribution-guide/api-development.md`.

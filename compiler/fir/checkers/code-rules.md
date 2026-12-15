# Checkers report UNSUPPORTED_FEATURE for disabled language features

Applies to:
```
*.kt
!checkers-component-generator
!testData
```

When code uses a feature whose `LanguageFeature` is disabled, checkers report `UNSUPPORTED_FEATURE`,
usually with `requireFeatureSupport`. A checker neither silently skips a regular error because the feature is disabled
(e.g. with `if (LanguageFeature.ContextParameters.isDisabled()) return`),
nor reports a different error in place of `UNSUPPORTED_FEATURE`.
A checker may skip other errors if it or another checker reports `UNSUPPORTED_FEATURE` for the same code.

This rule covers features that let users write something new, like `ContextParameters`.
It doesn't cover:

* Language features that only roll out a bug fix or a breaking change,
  like `ReportUpperBoundViolatedWithSamTypealiasedConstructors`. They usually have `enabledInProgressiveMode = true`,
  a `KTLC` issue, or a name starting with `Forbid`, `Prohibit` or `Report`.
* Errors on code that is valid without the feature.
* Warnings.
